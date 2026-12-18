#!/usr/bin/env python3
"""Prove a vanilla save and explicit session-lock release; does not stop Java.

Production use must supply the exact systemd unit and invocation. The caller
must separately guard admission, confirm the game is idle, stop the unit, and
not restart until this process has exited. No pointers, heap, syscall payloads
or trace text are output. Any incomplete proof exits nonzero.
"""
from __future__ import annotations

import argparse
from dataclasses import dataclass
import fcntl
import hashlib
import os
from pathlib import Path
import re
import secrets
import select
import signal
import stat
import subprocess
import time

TRACE=Path("/sys/kernel/tracing")
MAIN_WORLD=Path("/var/lib/copimine-fabric-test/server/CopiMine")
MAIN_UNIT="copimine-fabric-test.service"
EVENTS=("syscalls/sys_enter_fcntl","filelock/fcntl_setlk","syscalls/sys_exit_fcntl",
        "syscalls/sys_enter_close","syscalls/sys_exit_close")


class Fail(Exception):
    pass


def must(cond,code):
    if not cond:raise Fail(code)


@dataclass(frozen=True)
class Mark:
    dev: int
    ino: int
    size: int
    mtime: int
    sha: str


def file_mark(path):
    fd=os.open(path,os.O_RDONLY|os.O_NOFOLLOW)
    with os.fdopen(fd,"rb") as f:
        p=os.fstat(f.fileno())
        must(stat.S_ISREG(p.st_mode),"not_regular_save")
        must(0 < p.st_size <= 64*1024*1024,"invalid_save_size")
        digest=hashlib.file_digest(f,"sha256").hexdigest()
        v=os.fstat(f.fileno())
        tup=lambda s:(s.st_dev,s.st_ino,s.st_size,s.st_mtime_ns,s.st_ctime_ns)
        must(tup(p)==tup(v),"save_changed_during_read")
    return Mark(p.st_dev,p.st_ino,p.st_size,p.st_mtime_ns,digest)


def proc_start(proc):
    return int((proc/"stat").read_text().rsplit(")",1)[1].split()[19])


def unit_props(unit):
    out=subprocess.check_output(
        ["systemctl","show",unit,"-p","MainPID,InvocationID,ActiveState,WorkingDirectory"],
        text=True,timeout=5)
    return dict(line.split("=",1) for line in out.splitlines() if "=" in line)


def make_evidence(path,line):
    if path is None:return
    parent=path.parent
    st=parent.lstat()
    must(stat.S_ISDIR(st.st_mode) and st.st_uid==0 and not st.st_mode&0o077,"untrusted_evidence_directory")
    must(parent.resolve()==parent,"noncanonical_evidence_directory")
    fd=os.open(path,os.O_WRONLY|os.O_CREAT|os.O_EXCL|os.O_NOFOLLOW,0o600)
    with os.fdopen(fd,"w",encoding="ascii") as f:
        f.write(line+"\n");f.flush();os.fsync(f.fileno())


class Target:
    def __init__(self,a):
        self.pid=a.pid
        self.proc=Path(f"/proc/{a.pid}")
        self.world=a.world
        self.unit=a.unit
        self.inv=a.invocation
        self.start=proc_start(self.proc)
        must(a.world.is_absolute() and a.world.resolve()==a.world,"noncanonical_world")
        if a.disposable:
            must(not a.unit and not a.invocation,"invalid_disposable_args")
            must(bool(re.match(r"^/var/tmp/copimine-save-witness-[a-zA-Z0-9][a-zA-Z0-9.-]*/",str(a.world)+"/")),"disposable_world_not_private")
            must(a.world.parent==Path(os.readlink(self.proc/"cwd")) or a.world==Path(os.readlink(self.proc/"cwd")),"disposable_cwd_mismatch")
        else:
            must(a.world==MAIN_WORLD and a.unit==MAIN_UNIT and bool(re.fullmatch(r"[a-f0-9]{32}",a.invocation or "")),"unexpected_live_target")
        self.run_identity()
        self.lock=self.world/"session.lock"
        guard=self.lock.lstat()
        must(stat.S_ISREG(guard.st_mode),"lock_file_not_regular")
        self.dev=guard.st_dev
        self.ino=guard.st_ino
        self.tid,self.fd=self.unique_thread_and_lock()
        self.original=file_mark(self.world/"level.dat")
        self.old=None
        if (self.world/"level.dat_old").exists():self.old=file_mark(self.world/"level.dat_old")
        self.run_identity()

    def run_identity(self):
        must(proc_start(self.proc)==self.start,"process_identity_changed")
        if self.unit:
            values=unit_props(self.unit)
            must(values.get("WorkingDirectory")==str(self.world.parent),"unit_workdir_changed")
            must(values.get("MainPID")==str(self.pid) and values.get("InvocationID")==self.inv
                 and values.get("ActiveState")=="active","unit_identity_changed")

    def unique_thread_and_lock(self):
        tids=[]
        for t in (self.proc/"task").iterdir():
            try:
                if (t/"comm").read_text().strip()=="Server thread":tids.append(int(t.name))
            except FileNotFoundError:continue
        must(len(tids)==1,"nonunique_server_thread")
        fds=[]
        for f in (self.proc/"fd").iterdir():
            try:
                tgt=f.stat()
                if (tgt.st_dev,tgt.st_ino)!=(self.dev,self.ino):continue
                must(os.readlink(f)==str(self.lock),"lock_fd_path_mismatch")
                fdtext=(self.proc/"fdinfo"/f.name).read_text()
                pattern=rf"^lock:\s+\S+:\s+POSIX\s+ADVISORY\s+WRITE\s+{self.pid}\s+[0-9a-fA-F:]+\s+0\s+EOF\s*$"
                must(len(re.findall(pattern,fdtext,re.M))==1,"posix_write_lock_not_held")
                fds.append(int(f.name))
            except FileNotFoundError:continue
        must(len(fds)==1,"nonunique_lock_fd")
        return tids[0],fds[0]

    def initial_check(self):
        self.run_identity()
        must(self.unique_thread_and_lock()==(self.tid,self.fd),"armed_identity_changed")
        must(file_mark(self.world/"level.dat")==self.original,"initial_save_rotated")

    def exited_check(self):
        if self.proc.exists():
            try:
                must(proc_start(self.proc)==self.start,"pid_reused")
                state=(self.proc/"stat").read_text().rsplit(")",1)[1].split()[0]
                must(state in ("Z","X"),"process_still_running")
            except FileNotFoundError:pass
        if self.unit:
            until=time.monotonic()+5
            while True:
                row=unit_props(self.unit)
                must(row.get("InvocationID") in ("",self.inv),"invocation_restarted")
                must(row.get("MainPID") in ("0",str(self.pid)),"unit_pid_changed")
                if row.get("MainPID")=="0" and row.get("ActiveState") in ("inactive","failed"):break
                must(time.monotonic()<until,"unit_did_not_stop")
                time.sleep(.05)

    def saved_check(self,armed):
        current=file_mark(self.world/"level.dat")
        old=file_mark(self.world/"level.dat_old")
        now_lock=self.lock.lstat()
        must((now_lock.st_dev,now_lock.st_ino)==(self.dev,self.ino),"lock_identity_changed")
        must(current.dev==self.original.dev and current.ino!=self.original.ino
             and current.mtime>=armed,"fresh_level_dat_not_rotated")
        must((old.dev,old.ino,old.sha)==(self.original.dev,self.original.ino,self.original.sha),
             "level_dat_old_not_pre_stop")
        if self.old:
            must(old.ino!=self.old.ino,"level_dat_old_was_not_replaced")
        self.exited_check()


class Instance:
    def __init__(self,target):
        self.t=target
        self.root=TRACE/"instances"/("copimine_save_"+secrets.token_hex(8))
        self.owned=False

    def write(self,relative,body):
        (self.root/relative).write_text(str(body)+"\n",encoding="ascii")

    def __enter__(self):
        # If any setup leaves a partial instance, clean it on the same error.
        self.root.mkdir()
        self.owned=True
        try:
            t=self.t
            self.write("tracing_on",0)
            self.write("current_tracer","nop")
            self.write("events/enable",0)
            self.write("trace_clock","global")
            must("[global]" in (self.root/"trace_clock").read_text(),"global_trace_clock_missing")
            self.write("buffer_size_kb",128)
            self.write("trace","")
            dev=(os.major(t.dev)<<20)|os.minor(t.dev)
            pid=f"common_pid == {t.tid}"
            filters=(
                f"{pid} && fd == {t.fd} && cmd == {fcntl.F_SETLK}",
                f"{pid} && i_ino == {t.ino} && s_dev == {dev} && fl_type == {fcntl.F_UNLCK} && ret == 0",
                pid,f"{pid} && fd == {t.fd}",pid,
            )
            for event,expr in zip(EVENTS,filters,strict=True):
                stem=f"events/{event}"
                self.write(f"{stem}/filter",expr)
                parsed=(self.root/stem/"filter").read_text()
                must("parse_error" not in parsed and "common_pid" in parsed,"trace_filter_not_installed")
                self.write(f"{stem}/enable",1)
            t.initial_check()
            self.write("tracing_on",1)
            return self
        except BaseException:
            self.clean()
            raise

    def clean(self):
        if not self.owned:return
        try:
            self.write("tracing_on",0)
            self.write("events/enable",0)
        finally:
            self.root.rmdir()
            self.owned=False

    def __exit__(self,typ,value,tb):
        self.clean()

    def capture(self):
        self.write("tracing_on",0)
        allstats=list((self.root/"per_cpu").glob("cpu*/stats"))
        must(bool(allstats),"trace_stats_missing")
        for path in allstats:
            kv=dict(re.findall(r"^\s*(overrun|commit overrun|dropped events):\s*(\d+)",path.read_text(),re.M))
            must(len(kv)==3 and all(int(v)==0 for v in kv.values()),"trace_events_lost")
        with (self.root/"trace").open(encoding="ascii",errors="replace") as f:
            # Even an unexpectedly busy target cannot make us expose raw trace.
            buf=f.read(4*1024*1024+1)
        must(len(buf)<=4*1024*1024,"trace_too_large")
        return buf


def syscall_zero(body):
    return re.fullmatch(r"\s*(?:(?:ret\s*[:=]\s*)?0(?:x0+)?)\s*",body) is not None


def verify_trace(buf,tid):
    seq=["fcntl_in","unlock","fcntl_out","close_in","close_out"]
    found=[]
    proc=re.compile(rf"^.*?-{tid}\s+\[\d+\]\s+.*?\d+\.\d+:\s+(.*)$")
    for line in buf.splitlines():
        p=proc.match(line)
        if not p:continue
        s=p.group(1)
        kind=None
        ret=None
        if s.startswith(("sys_enter_fcntl:", "sys_fcntl(")):kind="fcntl_in"
        elif s.startswith("fcntl_setlk:"):kind="unlock"
        elif s.startswith(("sys_exit_fcntl:", "sys_fcntl ->")):
            kind="fcntl_out";ret=re.split(r":| ->",s,maxsplit=1)[-1]
        elif s.startswith(("sys_enter_close:", "sys_close(")):kind="close_in"
        elif s.startswith(("sys_exit_close:", "sys_close ->")):
            kind="close_out";ret=re.split(r":| ->",s,maxsplit=1)[-1]
        else:continue
        if len(found)==len(seq):
            must(kind not in ("fcntl_in","unlock","close_in"),"lock_descriptor_reused")
            continue
        if kind in ("fcntl_out","close_out") and kind!=seq[len(found)]:
            # Unrelated close/fcntl exits are expected only outside the syscall
            # sequence currently being witnessed for the known fd.
            if len(found) in (1,2,4):raise Fail("unexpected_syscall_exit")
            continue
        must(kind==seq[len(found)],f"invalid_syscall_order_{kind}_at_{len(found)}")
        if kind=="unlock":
            must(re.search(r"\bfl_type=F_UNLCK\b.*?\bret=0\b",s) is not None,"lock_release_not_confirmed")
        if ret is not None:must(syscall_zero(ret),"syscall_returned_error")
        found.append(kind)
    must(found==seq,"native_lock_release_not_witnessed")


def main():
    cli=argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--pid",required=True,type=int)
    cli.add_argument("--world",required=True,type=Path)
    cli.add_argument("--unit")
    cli.add_argument("--invocation")
    cli.add_argument("--disposable",action="store_true")
    cli.add_argument("--timeout",type=int,default=90)
    cli.add_argument("--ready-file",type=Path)
    cli.add_argument("--proof-file",type=Path)
    a=cli.parse_args()
    def interrupted(*unused):raise Fail("interrupted")
    for s in (signal.SIGTERM,signal.SIGINT,signal.SIGHUP):signal.signal(s,interrupted)
    try:
        must(os.geteuid()==0 and a.pid>1 and 5<=a.timeout<=300,"invalid_privilege_or_bounds")
        t=Target(a)
        fd=os.pidfd_open(t.pid)
        try:
            poll=select.poll();poll.register(fd,select.POLLIN)
            with Instance(t) as tr:
                armed=time.time_ns()
                line=f"WITNESS_ARMED pid={t.pid} tid={t.tid} fd={t.fd} invocation={t.inv or 'disposable'}"
                make_evidence(a.ready_file,line)
                print(line,flush=True)
                must(bool(poll.poll(a.timeout*1000)),"target_did_not_exit")
                t.exited_check()
                verify_trace(tr.capture(),t.tid)
                t.saved_check(armed)
        finally:os.close(fd)
        line=f"WITNESS_PASS pid={t.pid} invocation={t.inv or 'disposable'} flush_lock_and_level_rotation=verified"
        make_evidence(a.proof_file,line)
        print(line,flush=True)
        return 0
    except Fail as e:
        print("WITNESS_FAIL",str(e),flush=True)
        return 2
    except (OSError,ValueError,KeyError,IndexError,subprocess.SubprocessError) as e:
        print("WITNESS_FAIL",type(e).__name__,flush=True)
        return 2


if __name__=="__main__":raise SystemExit(main())

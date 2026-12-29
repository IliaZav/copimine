"""Isolated test backend only. No live credentials, mail, actor or accounts."""
from pathlib import Path
import tempfile,secrets,re
from backend.app import create_app
from backend.config import Settings
from fastapi.testclient import TestClient
with tempfile.TemporaryDirectory() as raw:
    root=Path(raw);name="LocalRegFixture";pw=secrets.token_urlsafe(27)
    cfg=Settings(database_url="sqlite:///"+str(root/"fixture.db"),secret_key=secrets.token_urlsafe(42),public_url="http://testserver",secure_cookies=False,
                 smtp_host="127.0.0.1",smtp_port=9,mail_domain_ready=True,game_root=root/"game",map_root=root/"maps",private=root/"private")
    with TestClient(create_app(cfg)) as c:
        def post(path,data):
            return c.post("/api/v7/"+path,json=data,headers={"Origin":"http://testserver","X-Review-CSRF":c.get("/api/v6/session").json()["csrf"]})
        data={"purpose":"register","username":name,"email":"fixture@example.invalid","password":pw,"terms":True,"consent":False}
        assert post("request-code",data).status_code==400
        data["consent"]=True
        reply=post("request-code",data); assert reply.status_code==200,(reply.status_code,reply.text[:150])
        challenge=reply.json()["challenge"]; assert "code" not in reply.json()
        with c.app.state.database.transaction() as db:
            mail=db.execute("SELECT body FROM cm_site_mail_outbox WHERE id=%s",(challenge,)).fetchone()["body"]
        code=re.search(r"\b\d{6}\b",mail)[0]
        user=post("confirm-code",{"challenge":challenge,"code":code});assert user.status_code==200,(user.status_code,user.text[:150])
        assert user.json()["user"]["role"]=="player"
        assert post("logout",{}).status_code==200
        assert post("login",{"username":name,"password":"not-real-incorrect"}).status_code==401
        result=post("login",{"username":name,"password":pw});assert result.status_code==200,(result.status_code,result.text[:150])
        assert c.get("/api/v6/session").json()["user"]["role"]=="player"
        print("PASS isolated: consent, request, confirm, player role, logout, wrong-password rejection, real login and session")

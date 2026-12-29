const fs=require("node:fs"),path=require("node:path"),z=require("node:zlib"),crypto=require("node:crypto");const [folder,exe,src]=process.argv.slice(2),data=fs.readFileSync(exe);
for (const name of ["features-v2.js","launcher.js"]){const desired=fs.readFileSync(path.join(src,name));let ok=false;
for (const f of fs.readdirSync(folder).filter(x=>x.endsWith(".js"))){const packed=fs.readFileSync(path.join(folder,f));let candidate;try{candidate=z.brotliDecompressSync(packed)}catch{candidate=packed}if(candidate.equals(desired)&&data.includes(packed)){ok=true;break}}
if(!ok)throw Error("Not established: "+name);
console.log("PE contains exact embedded "+name+" "+crypto.createHash("sha256").update(desired).digest("hex"));}

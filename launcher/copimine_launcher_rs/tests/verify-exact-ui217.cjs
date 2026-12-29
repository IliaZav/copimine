const fs=require("node:fs"),path=require("node:path"),z=require("node:zlib"),crypto=require("node:crypto");
const [folder,exe,src,basePacked,baseExe]=process.argv.slice(2);
const digest=b=>crypto.createHash("sha256").update(b).digest("hex");
function readPacked(dir,executable){
 const exeBytes=fs.readFileSync(executable), result=new Map();
 for(const f of fs.readdirSync(dir)){
   const p=path.join(dir,f);if(!fs.statSync(p).isFile())continue;
   const blob=fs.readFileSync(p);if(!exeBytes.includes(blob))continue;
   let decoded;try{decoded=z.brotliDecompressSync(blob)}catch{decoded=blob}
   result.set(digest(decoded),{f,bytes:decoded});
   result.set(digest(blob),{f,bytes:blob});
 }
 return result;
}
const current=readPacked(folder,exe), baseline=readPacked(basePacked,baseExe);
const found=[];const missing=[];
function walk(dir){for(const f of fs.readdirSync(dir)){const p=path.join(dir,f);if(fs.statSync(p).isDirectory())walk(p);else{const n=path.relative(src,p).replaceAll("\\","/"), key=digest(fs.readFileSync(p));if(current.has(key)){found.push(n)}else{missing.push(n)}}}}
walk(src);
const essential=["scripts/features-v2.js","scripts/launcher.js","styles/features-v2.css","styles/launcher.css","styles/seasons-rich.css","styles/seasons.css"];
for(const n of essential)if(!found.includes(n))throw Error("Essential actual embedded asset not verified: "+n);
console.log("PE raw/decompressed exact assets",found.length,"missing",missing);
for(const n of missing){
 // Tauri transforms HTML (CSP/syntax) at codegen. Matching old PE embedded
 // HTML payloads by identical content digest is independent of original file line endings.
 if(!n.endsWith(".html"))throw Error("Non-HTML asset missing: "+n);
}
const currentHtml=[...current.values()].filter(x=>x.f.endsWith(".html"));
const oldHtml=[...baseline.values()].filter(x=>x.f.endsWith(".html"));
const unique=(arr)=>new Set(arr.filter(x=>x.bytes.toString("utf8").includes("<html")).map(x=>digest(x.bytes)));
const a=unique(oldHtml),b=unique(currentHtml);
console.log("Embedded Tauri-transformed HTML",a.size,b.size,"matching",[...a].filter(h=>b.has(h)).length);
if(a.size===0||a.size!==b.size||[...a].some(h=>!b.has(h)))throw Error("Old vs new embedded HTML bytes changed");
console.log("EXACT_PREVIOUS_DESIGN_ASSETS_PASS");

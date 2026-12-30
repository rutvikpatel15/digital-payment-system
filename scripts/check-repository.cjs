const {execFileSync}=require('node:child_process')
const fs=require('node:fs'),path=require('node:path').posix
const files=execFileSync('git',['ls-files','-z','--cached','--others','--exclude-standard'],{encoding:'utf8'}).split('\0').filter(f=>f&&fs.existsSync(f))
const set=new Set(files)
let n=0,m=0,err=0
function fail(...a){console.log(...a);err++}
for(let f of files.filter(f=>f.endsWith('.md'))){
m++;const s=fs.readFileSync(f,'utf8')
for(let [,u] of s.matchAll(/\[[^\]]*\]\(([^)\s]+)\)/g)){
if(/^\w+:/.test(u))continue;n++
let [name,anchor]=u.split('#'),dest=name?path.normalize(path.join(path.dirname(f),decodeURIComponent(name))):f
if(!set.has(dest)&&!files.some(x=>x.startsWith(dest.replace(/\/$/,'')+'/')))fail('missing',f,u)
else if(anchor&&dest.endsWith('.md')&&!fs.readFileSync(dest,'utf8').split('\n').some(x=>x.replace(/^#+ +/,'').trim().toLowerCase().replace(/[^a-z0-9 _-]/g,'').replaceAll(' ','-')===anchor))fail('anchor',f,u)
else if(anchor&&dest.endsWith('.java')&&!fs.readFileSync(dest,'utf8').split('\n')[Number(anchor.slice(1))-1]?.trim())fail('source',u)
}}
const secrets = [
  /-----BEGIN (?:RSA |EC |OPENSSH |DSA )?PRIVATE KEY-----/,
  /\b(?:gh[pousr]_[A-Za-z0-9]{30,}|github_pat_[\w]{60,}|AKIA[A-Z0-9]{16}|sk-[A-Za-z0-9_-]{32,})/,
  /\b(?:password|api[_-]?key|secret|access[_-]?token)\s*[:=]\s*["']?[A-Za-z0-9+/=_-]{22,}["']?\s*$/im,
  /\b(?:https?|postgres(?:ql)?):\/\/[^\s/:]+:[^\s/@]+@/i
]
for(const file of files){
  if(/(^|\/)\.env(?!\.example$)(\.|$)|\.(pfx|p12|key|pem|jks|pgpass)$/i.test(file)) {fail('Sensitive path',file);continue}
  const data=fs.readFileSync(file)
  if(data.includes(0))continue
  const content=data.toString('utf8')
  if(secrets.some(pattern=>pattern.test(content)))fail('Possible credential in',file)
  if(file.endsWith('.md')){
    const charts=content.match(/^(?:\s*)(?:~~~|\x60{3})mermaid\s*$/gm)||[]
    const blocks=[...content.matchAll(/(~~~|\x60{3})mermaid\s*\n([\s\S]*?)\1/g)]
    if(charts.length!==blocks.length)fail('Unclosed Mermaid block',file)
    for(const [, ,diagram] of blocks){
      if(!/^\s*(?:graph |flowchart |sequenceDiagram|classDiagram|erDiagram|stateDiagram|journey|gantt|pie)/.test(diagram))fail('Unknown diagram',file)
      if(process.env.MERMAID_CLI)execFileSync(process.env.MERMAID_CLI,['-i','-','-o','target/diagram-check.svg'],{input:diagram})
    }
  }
}
console.log(m,'Markdown files,',n,'local references,',files.length,'repository paths')
if(err)process.exitCode=1

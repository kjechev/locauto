// Normalises every yearly file into {y,make,mod,text,fuel,kw,gb,mix}
const X=require('xlsx'),fs=require('fs');const out=[];
const num=v=>{const n=parseFloat(String(v??'').replace(',','.'));return isFinite(n)?n:null};
const S=v=>String(v??'').replace(/"/g,'').replace(/\s+/g,' ').trim();
const push=(y,make,mod,text,fuel,kw,gb,mix)=>{make=S(make);text=S(text);if(!make||!text||!num(kw))return;out.push({y,make,mod:S(mod),text,fuel:S(fuel),kw:Math.round(num(kw)),gb:S(gb),mix:num(mix)})};
const C={2001:[0,null,1,4,6,7,10],2002:[1,null,2,7,9,10,13],2003:[0,null,1,4,6,7,10],2004:[0,null,1,4,6,7,10],2005:[0,null,1,10,4,5,8],2006:[0,null,1,4,6,7,10],2007:[0,null,1,10,4,5,8],2008:[0,null,1,10,4,5,8],2009:[0,null,1,10,4,5,8],2010:[0,null,1,10,4,5,8],2011:[0,1,3,6,8,9,12],2012:[0,1,3,6,9,10,13],2013:[0,1,3,6,9,10,13],2014:[0,1,3,6,9,10,13],2015:[0,1,4,7,10,12,15]};
for(const y of Object.keys(C)){const c=C[y];for(const f of fs.readdirSync('fr/'+y)){const p='fr/'+y+'/'+f;let sheets;
 if(/csv$/i.test(f))sheets=[fs.readFileSync(p,'latin1').split(/\r?\n/).map(l=>l.split(';'))];
 else{const w=X.readFile(p);const n=w.SheetNames.filter(n=>!/palmares|GPL$|GNV|MODELE|VEHIC/i.test(n)||/ SS GPL|COMPLET/.test(n));sheets=n.map(n=>X.utils.sheet_to_json(w.Sheets[n],{header:1}))}
 for(const rows of sheets)for(const r of rows)push(+y,r[c[0]],c[1]==null?'':r[c[1]],r[c[2]],r[c[3]],r[c[4]],r[c[5]],r[c[6]])}}
const L=fs.readFileSync('ademe.csv','utf8').replace(/^\uFEFF/,'').split(/\r?\n/).map(l=>(l.match(/("([^"]|"")*"|[^;]*)(;|$)/g)||[]).map(s=>s.replace(/;$/,'').replace(/^"|"$/g,'')));
for(const r of L.slice(1))if(r.length>30)out.push({y:2025,make:S(r[0]),mod:S(r[1]),text:S(r[4]),fuel:S(r[5]),kw:Math.round(num(r[10])||num(r[11])||0),gb:/AUTO|VARI/.test(r[14])?'A':'M',mix:num(r[24]),cc:num(r[7])});
fs.writeFileSync('all.json',JSON.stringify(out));
const cnt=(k,n)=>{const m={};out.forEach(o=>{const v=typeof k=='function'?k(o):o[k];m[v]=(m[v]||0)+1});return Object.entries(m).sort((a,b)=>b[1]-a[1]).slice(0,n).map(e=>e.join(':')).join(', ')};
console.log(out.length,'\nY',cnt('y',30),'\nF',cnt('fuel',40),'\nGB',cnt(o=>o.gb.replace(/\d/g,''),30),'\nMK',cnt('make',200));
console.log([...new Set(out.filter(o=>/ASTRA/.test(o.text)&&/OPEL/.test(o.make)).map(o=>[o.y,o.mod,o.text,o.kw,o.fuel].join('|')))].filter((_,i)=>i%25==0).slice(0,40).join('\n'));
console.log('recent',[...new Set(out.filter(o=>o.y==2025).map(o=>o.make+'|'+o.mod+'|'+o.text+'|'+o.cc))].filter((_,i)=>i%150==0).join('\n'));

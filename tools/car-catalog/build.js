const fs=require('fs');let R=JSON.parse(fs.readFileSync('all.json'));
const MK={'MERCEDES':'Mercedes-Benz','MERCEDES BENZ':'Mercedes-Benz','MERCEDES-BENZ':'Mercedes-Benz','MERCEDES AMG':'Mercedes-Benz','B.M.W.':'BMW','BMW':'BMW','BMW I':'BMW','ALFA-ROMEO':'Alfa Romeo','ALFA ROMEO':'Alfa Romeo','LADA-VAZ':'Lada','LADA':'Lada','M.G.':'MG','MG':'MG','ROLLS ROYCE':'Rolls-Royce','ROLLS ROYC':'Rolls-Royce','ROLLS-ROYCE':'Rolls-Royce','LAMBORGHIN':'Lamborghini','RENAULT TECH':'Renault','JAGUAR LAND ROVER LIMITED':'Land Rover','QUATTRO':'Audi','DS':'DS','KIA':'Kia','SSANGYONG':'SsangYong','SMART':'Smart','MINI':'Mini'};
const SKIP=/DIJEAU|IVECO|DANGEL|LTI|CARBODIES|MEGA|LONDON|CNG-TECH|HOMMELL|PGO|MIA|DAIMLER|MAYBACH|TVR/;
const title=s=>s.toLowerCase().replace(/(^|[ -])([a-z])/g,(m,a,b)=>a+b.toUpperCase());
const FU={ES:'P',ESSENCE:'P',EH:'P','ESS+ELEC HNR':'P',SUPERETHANOL:'P',FE:'P',GO:'D',GAZOLE:'D',GH:'D','GAZ+ELEC HNR':'D',EL:'E',ELECTRIC:'E','ES/GP':'PL','GP/ES':'PL','ESS+G.P.L.':'PL','ES/GN':'PC','GN/ES':'PC',GN:'C',EE:'PE','ELEC+ESSENC HR':'PE',GL:'DE','ELEC+GAZOLE HR':'DE'};
const BODY='BREAK|COUPE|COUPÉ|CABRIOLET|CABRIO|CAB|CC|GTC|TWINTOP|SPORTS TOURER|TOURER|TOURING|AVANT|SPORTBACK|ALLROAD|SW|ESTATE|KOMBI|COMBI|VARIANT|PLUS|BERLINE|ROADSTER|SPORTWAGON|SPORTSWAGON|SPORT|CROSSWAGON|CLUBMAN|COUNTRYMAN|PACEMAN|SPORTSTOURER|SPYDER|SPIDER|GT|HATCHBACK|SEDAN|WAGON|VAN|VP|BUSINESS|SOCIETE|AFFAIRES|XL|XTRA|5P|3P|4P|5 PORTES|3 PORTES|4 PORTES|ALLTRACK|SCOUT|CROSS|ACTIVE|LIMOUSINE';
const bodyRe=new RegExp('^(?:(?:'+BODY+')(?: |$))+');
const fix=s=>/Ã/.test(s)?Buffer.from(s,'latin1').toString('utf8'):s;
const norm=s=>fix(s).toUpperCase().normalize('NFD').replace(/[\u0300-\u036f]/g,'').replace(/[()'`,]/g,m=>m===','?'.':' ').replace(/\s+/g,' ').trim();
R=R.filter(r=>!SKIP.test(r.make)&&FU[r.fuel]&&r.kw>0&&r.kw<1200);
for(const r of R){r.M=MK[r.make]||title(r.make);r.t=norm(r.text);r.m=norm(r.mod||'')
 if(r.t.startsWith(norm(r.make)+' '))r.t=r.t.slice(norm(r.make).length+1);
 if(r.m.startsWith(norm(r.make)+' '))r.m=r.m.slice(norm(r.make).length+1)}
const bmw=t=>{let m;if(m=t.match(/^(?:SERIE )?([1-8])(?:\d\d[A-Z]*|[ ]|$)/))return'SERIE '+m[1];if(m=t.match(/^(I?X[1-7M]|Z[348]|I[3-8X]|M[2-8]|M1)\b/))return m[1];if(m=t.match(/^M(\d)\d\d/))return 'SERIE '+m[1];return null};
const merc=t=>{let m=t.replace(/^(NOUVELLE |CLASSE )/,'').replace(/^AMG /,'').match(/^(GLA|GLB|GLC|GLE|GLS|GLK|GL|CLA|CLC|CLK|CLS|SLK|SLC|SLS|SLR|SL|CL|ML|EQ[A-EVTS]|A|B|C|E|G|M|R|S|V|VITO|VIANO|VANEO|SPRINTER|CITAN|MARCO POLO|X)(?=[ \d]|$)/);return m?(m[1].length==1?'CLASSE '+m[1]:m[1]):null};
// Known models per make come from the files that name the model in its own column.
const D={};for(const r of R)if(r.m){(D[r.M]??={});D[r.M][r.m]=(D[r.M][r.m]||0)+1}
const clean=m=>{for(;;){const n=m.replace(new RegExp(' (?:'+BODY+')$'),'').replace(/ (II|III|IV|V|VI|VII|\d)$/,(x,d)=>/^\d$/.test(d)&&!/(GOLF|POLO|MEGANE|CLIO|FOCUS|LEON|IBIZA|FABIA|CADDY)/.test(m)?x:'');if(n===m)return n;m=n}};
for(const r of R){let m=null;
 if(r.M==='BMW')m=bmw(r.t)||bmw(r.m);else if(r.M==='Mercedes-Benz')m=merc(r.t)||merc(r.m);
 else if(r.m)m=clean(r.m);
 else{const t=r.t;let best='';for(const k in D[r.M]||{})if((t===k||t.startsWith(k+' '))&&k.length>best.length)best=k;
  if(best)m=clean(best);else{const a=t.replace(/^(NOUVELLE|NOUVEAU) /,'').split(' ');m=a[0];if(a[1]&&/^(ROVER|CRUISER|COOPER|ONE|WAGON|CHEROKEE|VOYAGER|FE|VITARA|HIGH|ROMEO|TYPE)$/.test(a[1]))m+=' '+a[1];if(/^\d[.]\d/.test(m)||/\d[A-Z]*[.]/.test(m))m=null}}
 r.model=m&&post(r.M,m,r.t)}
function post(M,m,t){
 if(M==='Peugeot'){const x=m.match(/^([1-9]0[5-8]|[1-9]00[78]|206\+)/);if(x)return x[1]}
 if(M==='Audi'){const x=m.match(/^(A[1-8]|S[1-8]|RS ?[2-7]|Q[2-8]|SQ[2-8]|R8|TT ?RS|TTS?|80|100)(?=3P|5P|AVANT|CHASSIS|L|ROADSTER|COUPE|LIMOUSINE| |$)/);if(x)return x[1].replace('RS ','RS').replace('TTRS','TT RS');if(m==='RS'){const z=t.match(/RS ?(E-TRON|[2-7]|Q[2-8])/);return z?'RS'+(z[1].length>2?' ':'')+z[1]:null}if(/ALLROAD/.test(m))return'ALLROAD';if(/^TT/.test(m))return'TT'}
 if(M==='Citroen'){const x=m.match(/^(C[1-8]|DS[3-7])(BREAK|V6)$/);if(x)return x[1];if(m==='GRAND')return'C4 PICASSO'}
 if(M==='Renault'){if(m==='GRAND')return/ESPACE/.test(t)?'ESPACE':/MODUS/.test(t)?'MODUS':'SCENIC';if(m==='VEL')return'VEL SATIS';if(m==='MEGANE SCENIC')return'SCENIC';m=m.replace(/ (TPMR|Z[.]E)$/,'')}
 if(M==='Volkswagen'){if(/^NEW|BEETLE/.test(m))return'BEETLE';if(/^LT/.test(m))return'LT';if(m==='TOUREG')return'TOUAREG';if(/^CALIFORNIA/.test(m))return'CALIFORNIA';if(/^MULTIVAN/.test(m))return'MULTIVAN';if(m==='TRANSPORT')return'TRANSPORTER';if(m==='CROSS'||m==='CROSSPOLO')return'POLO'}
 if(M==='Ford'){if(m==='CMAX')return'C-MAX';if(m==='SMAX')return'S-MAX'}
 if(M==='Opel'){if(m==='COMBO-C')return'COMBO'}
 if(M==='Toyota'){if(m==='RAV')return'RAV4';if(/^MR/.test(m))return'MR2';if(m==='HI')return'HIACE';if(/^LAND CRUISER/.test(m))return'LAND CRUISER';if(m==='YARIS HYBRID')return'YARIS'}
 if(M==='Nissan'){if(m==='370')return'370Z';if(/^LEAF/.test(m))return'LEAF'}
 if(M==='Mini')return /COUNTRYMAN/.test(t)?'COUNTRYMAN':/CLUBMAN/.test(t)?'CLUBMAN':/PACEMAN/.test(t)?'PACEMAN':'MINI';
 let x;
 if(M==='Porsche')return(m.match(/^(911|918|928|968|BOXSTER|CAYENNE|CAYMAN|MACAN|PANAMERA|TAYCAN)/)||[])[1]||(/^CARRERA/.test(m)?'911':null);
 if(M==='Volvo'){if(x=m.match(/^(XC ?\d\d|[CSV]\d\d)/))return m==='V70XC'?'XC70':x[1]+(/CROSS COUNTRY/.test(m)?' CROSS COUNTRY':'')}
 if(M==='Hyundai'&&(x=m.match(/^(IX?) ?(\d\d)/)))return x[1]+x[2];
 if(M==='Kia'){if(/^(PRO_?CEE|PROCEED)/.test(m))return'PROCEED';if(/^CEE/.test(m))return'CEED';if(/^RIO/.test(m))return'RIO';if(m==='OPIRUS')return'OPIRIUS';if(m==='NEW')return null}
 if(M==='Mazda'){if(x=m.match(/^MAZDA ?(\d)$/))return x[1];if(/^(626|323)/.test(m))return m.slice(0,3);if(/^121/.test(m))return'121'}
 if(M==='Fiat'){if(m==='GRANDE')return'PUNTO';if(m==='4X4'||m==='CROSS')return null;if(/^500C/.test(m))return'500C';m=m.replace(/ ABARTH$/,'')}
 if(M==='Alfa Romeo'){if(x=m.match(/^(147|156)/))return x[1];if(m==='ALFA')return null;if(m==='AR8C')return'8C COMPETIZIONE';m=m.replace(/ QUADRIFOGLIO$/,'')}
 if(M==='Seat'){if(m==='LEEON')return'LEON';if(m==='CUPRA')return null;m=m.replace(/ (SC|ST|X-PERIENCE|4 FREETRACK|FREETRACK)$/,'')}
 if(M==='Honda'){if(m==='CRZ')return'CR-Z';if(m==='S')return'S2000'}
 if(M==='Smart'&&!/^(FORTWO|FORFOUR|ROADSTER|CROSSBLADE)/.test(m))return'FORTWO';
 if(M==='Lada'&&(m==='LADA'||/^4 ?X/.test(m)))return'NIVA 4X4';
 if(M==='Daewoo'&&m==='KLAOS')return'KALOS';if(M==='Chevrolet'&&m==='TRANS')return null;if(M==='Suzuki'&&m==='WAGON')return'WAGON R';
 if(M==='Mitsubishi'&&m==='NOUVEL')return null;if(M==='Jeep'){m=m.replace(/ (SRT8|UNLIMITED)$/,'')}
 if(M==='Audi'&&m==='HYBRID')return null;
 return m.replace(/ 4X4$/,'')}
const TECH=['BLUEHDI','E-HDI','HDI','BLUE DCI','DCI','CDTI','DTI','DI','SDI','BLUETDI','TDI','TFSI','FSI','ETSI','E-TSI','TSI','TGI','MPI','GTI','GTD','JTDM','JTD','MULTIJET','MULTIAIR','TB','T-JET','TWINAIR','TWIN AIR','TWIN SPARK','TS','JTS','FIRE','CRDI','T-GDI','TGDI','GDI','CVVT','BLUEMOTION','PURETECH','THP','VTI','VVT-I','D-4D','D-CAT','TDCI','TDDI','DURATEC','ECOBOOST','ECOBLUE','TWINPORT','TURBO','T','I-VTEC','VTEC','I-DTEC','I-CTDI','CTDI','SKYACTIV-D','SKYACTIV-G','MZR-CD','MZR','DI-D','DID','MIVEC','DDIS','BOXER','TCE','E-TECH','DIG-T','DIG-S','CDI','KOMPRESSOR','BLUETEC','CGI','HYBRID','TD','TDV6','SDV6','TD4','TDV8','V6','V8','V10','V12','W12','16V','8V','CNG','GPL'];
const PRETTY={'BLUEHDI':'BlueHDi','E-HDI':'e-HDi','HDI':'HDi','DCI':'dCi','BLUE DCI':'Blue dCi','PURETECH':'PureTech','TWINPORT':'Twinport','TURBO':'Turbo','CRDI':'CRDi','TCE':'TCe','TDCI':'TDCi','ECOBOOST':'EcoBoost','ECOBLUE':'EcoBlue','HYBRID':'Hybrid','MULTIJET':'MultiJet','MULTIAIR':'MultiAir','T-JET':'T-Jet','TWINAIR':'TwinAir','TWIN AIR':'TwinAir','JTDM':'JTDm','VTI':'VTi','VVT-I':'VVT-i','KOMPRESSOR':'Kompressor','BLUETEC':'BlueTec','SKYACTIV-D':'Skyactiv-D','SKYACTIV-G':'Skyactiv-G','DDIS':'DDiS','E-TECH':'E-Tech'};
const esc=s=>s.replace(/[.*+?^${}()|[\]\\]/g,'\\$&');
const tre=TECH.map(t=>[t,new RegExp('(?:^|[^A-Z0-9-])(?:\\d[.]\\d ?L? ?)?'+esc(t)+'(?=$|[^A-Z0-9-])')]);
const label=r=>{let t=' '+r.t+' ';const mm=r.t.match(/(?:^|[ A-Z])(\d[.]\d)(?!\d)/);let d=mm?mm[1]:null;
 if(r.M==='BMW'){const x=r.t.match(/\b((?:M|X?S?DRIVE ?)?\d{2,3} ?(?:XDRIVE|SDRIVE)? ?(?:CI|CD|TD|TI|XI|XD|IX|IS|CS|D|I|E|L[ID]?)?)\b/);return x?x[1].replace(/([A-Z ]*)(\d+) ?(.*)/,(_,a,b,c)=>(a+b+c.toLowerCase().replace('xdrive',' xDrive').replace('sdrive',' sDrive'))).replace('XDRIVE','xDrive').replace('SDRIVE','sDrive').trim():null}
 if(r.M==='Mercedes-Benz'){const x=r.t.match(/\b(\d{2,3})\b ?(CDI|BLUETEC|KOMPRESSOR|CGI|AMG|D|E|DE|HYBRID|K)?\b/);return x?x[1]+(x[2]?' '+(PRETTY[x[2]]||(x[2].length<3?x[2].toLowerCase():x[2])):''):null}
 if(!d&&r.cc>400)d=(Math.round(r.cc/100)/10).toFixed(1);
 const te=tre.find(([k,re])=>re.test(t));return [d,te&&(PRETTY[te[0]]||te[0])].filter(Boolean).join(' ')||null};
const G={};for(const r of R){if(!r.model||r.model.length<1)continue;const fu=FU[r.fuel];const lb=label(r)||'';const g=/^(M)/.test(r.gb)?'M':/^[AVDSN]/.test(r.gb)?'A':'';
 const k=[r.M,r.model,fu,lb,r.kw,g].join('|');(G[k]??={a:r.y,b:r.y,c:[],n:0});const o=G[k];o.a=Math.min(o.a,r.y);o.b=Math.max(o.b,r.y);o.n++;if(r.mix>1&&r.mix<40&&!/E/.test(fu))o.c.push(r.mix)}
const KEEP=/^(ASX|CR-Z|C-HR|MPV|NSX|GTV|GTR|GT-R|BRZ|WRX|XV|GTS|ION|SRT8|CITIGO)$/;const pm0=w=>({'I-MIEV':'i-MiEV','CEED':'Ceed','PROCEED':'ProCeed','ION':'iOn'})[w]||(/^IX?\d\d$/.test(w)?w.toLowerCase():KEEP.test(w)?w:null);const pm=m=>m.split(' ').length==1&&pm0(m)?pm0(m):pm1(m);const pm1=m=>m.split(' ').map(w=>/^(CLASSE)$/.test(w)?'':/\d/.test(w)||w.length<=2||/^(SUV|GLA|GLB|GLC|GLE|GLS|GLK|CLA|CLC|CLK|CLS|SLK|SLC|SLS|SLR|RAV|HR-V|CR-V|MGB|RCZ|RSQ|TTS|CRZ|FTO|XKR|XJR|CTS|SRX|STS|ATS|BLS|XLR|LFA|FR-V|EQA|EQB|EQC|EQE|EQS|EQV)$/.test(w)?w:title(w)).filter(Boolean).join(' ').replace(/^Serie (\d)/,'$1 Series').replace(/^I(X?\d?)$/,'i$1');
let kwOut;const out=[];for(const k in G){const[M,m,f,l,kw,g]=k.split('|');const o=G[k];o.c.sort((a,b)=>a-b);const c=o.c.length?o.c[o.c.length>>1]:null;if(f==='E')kwOut=o.b>=2025?'':kw;else kwOut=+kw;out.push([M,M==='Mercedes-Benz'&&m.startsWith('CLASSE')?m.slice(7)+'-Class':pm(m),f,l,kwOut,g,o.a,o.b,c?Math.round(c*10):''])}
out.sort((a,b)=>a[0].localeCompare(b[0])||a[1].localeCompare(b[1],'en',{numeric:true})||a[3].localeCompare(b[3])||a[4]-b[4]);
fs.writeFileSync('cars.tsv',out.map(r=>r.join('\t')).join('\n')+'\n');
const by={};out.forEach(r=>{(by[r[0]]??={});by[r[0]][r[1]]=(by[r[0]][r[1]]||0)+1});
console.log(out.length,'variants',Object.keys(by).length,'makes',fs.statSync('cars.tsv').size,'bytes; no label',out.filter(r=>!r[3]).length);
if(process.argv[2])for(const m of process.argv[2].split(','))console.log('##',m,Object.entries(by[m]||{}).map(e=>e.join(':')).join(', '));else console.log(Object.entries(by).map(([k,v])=>k+':'+Object.keys(v).length).join(', '));

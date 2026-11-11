# Generates three interactive prototypes (shared small interaction engine, distinct visual systems & layouts)
ENGINE = r'''
const svg=document.getElementById('cv'),world=document.getElementById('world'),edges=document.getElementById('edges'),nodes=document.getElementById('nodes');
let T={x:0,y:0,k:1},sel=null,mode=null,notes=[],links=[],nid=1;
const W=()=>svg.clientWidth,H=()=>svg.clientHeight;
function apply(){world.setAttribute('transform',`translate(${T.x},${T.y}) scale(${T.k})`);document.getElementById('zoom').textContent=Math.round(T.k*100)+'%';document.getElementById('grid').style.backgroundSize=(32*T.k)+'px '+(32*T.k)+'px';document.getElementById('grid').style.backgroundPosition=T.x+'px '+T.y+'px';mini()}
function toWorld(px,py){const r=svg.getBoundingClientRect();return{x:(px-r.left-T.x)/T.k,y:(py-r.top-T.y)/T.k}}
function addNote(x,y,t,c){const n={id:nid++,x,y,w:150,h:84,t:t||'New idea',c:c||0};notes.push(n);draw();return n}
function link(a,b){if(a==b||links.some(l=>(l[0]==a&&l[1]==b)))return;links.push([a,b]);draw()}
function draw(){edges.innerHTML='';nodes.innerHTML='';
 links.forEach(([a,b])=>{const A=notes.find(n=>n.id==a),B=notes.find(n=>n.id==b);if(!A||!B)return;const x1=A.x+A.w/2,y1=A.y+A.h/2,x2=B.x+B.w/2,y2=B.y+B.h/2;const p=document.createElementNS('http://www.w3.org/2000/svg','path');p.setAttribute('d',`M${x1},${y1} C${x1+(x2-x1)/2},${y1} ${x1+(x2-x1)/2},${y2} ${x2},${y2}`);p.setAttribute('class','edge');edges.appendChild(p)});
 notes.forEach(n=>{const g=document.createElementNS('http://www.w3.org/2000/svg','g');g.setAttribute('class','node c'+n.c+(sel==n.id?' sel':''));g.setAttribute('transform',`translate(${n.x},${n.y})`);
  g.innerHTML=`<rect class="body" width="${n.w}" height="${n.h}" rx="${THEME.r}"/><text x="14" y="30" class="ttl">${n.t}</text><text x="14" y="54" class="sub">tap twice to edit</text>`+(sel==n.id?`<circle class="handle" cx="${n.w}" cy="${n.h/2}" r="10"/><rect class="rs" x="${n.w-8}" y="${n.h-8}" width="14" height="14" rx="3"/>`:'');
  let drag=null,lp=null,moved=false;
  g.addEventListener('pointerdown',e=>{e.stopPropagation();sel=n.id;const w0=toWorld(e.clientX,e.clientY);const onHandle=e.target.classList.contains('handle');drag={w0,n0:{x:n.x,y:n.y},handle:onHandle};moved=false;g.setPointerCapture(e.pointerId);if(!onHandle)lp=setTimeout(()=>{if(!moved)radial(e.clientX,e.clientY,n)},550);draw2()});
  g.addEventListener('pointermove',e=>{if(!drag)return;const w=toWorld(e.clientX,e.clientY);if(Math.hypot(w.x-drag.w0.x,w.y-drag.w0.y)>4){moved=true;clearTimeout(lp)}
    if(drag.handle){tmp(n,w)}else if(moved){n.x=drag.n0.x+w.x-drag.w0.x;n.y=drag.n0.y+w.y-drag.w0.y;g.setAttribute('transform',`translate(${n.x},${n.y})`);redge()}});
  g.addEventListener('pointerup',e=>{clearTimeout(lp);if(drag&&drag.handle){const w=toWorld(e.clientX,e.clientY);const t=notes.find(m=>m!=n&&w.x>m.x&&w.x<m.x+m.w&&w.y>m.y&&w.y<m.y+m.h);if(t)link(n.id,t.id);else draw()}drag=null;draw()});
  nodes.appendChild(g)})}
function draw2(){document.querySelectorAll('.node').forEach(()=>{});document.getElementById('sel').textContent=sel?'1 selected':'nothing selected';}
function redge(){const s=sel;edges.innerHTML='';links.forEach(([a,b])=>{const A=notes.find(n=>n.id==a),B=notes.find(n=>n.id==b);const x1=A.x+A.w/2,y1=A.y+A.h/2,x2=B.x+B.w/2,y2=B.y+B.h/2;const p=document.createElementNS('http://www.w3.org/2000/svg','path');p.setAttribute('d',`M${x1},${y1} C${x1+(x2-x1)/2},${y1} ${x1+(x2-x1)/2},${y2} ${x2},${y2}`);p.setAttribute('class','edge');edges.appendChild(p)})}
function tmp(n,w){redge();const p=document.createElementNS('http://www.w3.org/2000/svg','path');p.setAttribute('d',`M${n.x+n.w},${n.y+n.h/2} L${w.x},${w.y}`);p.setAttribute('class','edge tmp');edges.appendChild(p)}
function radial(cx,cy,n){closeRadial();const r=document.createElement('div');r.id='radial';r.style.left=cx+'px';r.style.top=cy+'px';
 const items=['＋ Note','⌁ Link','◐ Colour','⧉ Copy','🗑 Delete','☑ Task','🖼 Image'];items.forEach((t,i)=>{const a=-Math.PI/2+i*2*Math.PI/items.length,b=document.createElement('button');b.textContent=t;b.style.transform=`translate(${Math.cos(a)*86}px,${Math.sin(a)*86}px)`;b.style.transitionDelay=(i*20)+'ms';b.onclick=()=>{if(t.includes('Delete')){notes=notes.filter(m=>m!=n);links=links.filter(l=>l[0]!=n.id&&l[1]!=n.id);sel=null}else if(t.includes('Copy'))addNote(n.x+30,n.y+30,n.t,n.c);else if(t.includes('Colour'))n.c=(n.c+1)%4;else if(t.includes('Note'))addNote(n.x+190,n.y,'Child',n.c);closeRadial();draw()};r.appendChild(b)});document.body.appendChild(r);requestAnimationFrame(()=>r.classList.add('open'))}
function closeRadial(){const r=document.getElementById('radial');if(r)r.remove()}
let pan=null,pts=new Map(),pd=0;
svg.addEventListener('pointerdown',e=>{closeRadial();pts.set(e.pointerId,e);pan={x:e.clientX,y:e.clientY,tx:T.x,ty:T.y};sel=null;draw();svg.setPointerCapture(e.pointerId)});
svg.addEventListener('pointermove',e=>{if(!pts.has(e.pointerId))return;pts.set(e.pointerId,e);if(pts.size==2){const [a,b]=[...pts.values()];const d=Math.hypot(a.clientX-b.clientX,a.clientY-b.clientY);if(pd)zoomBy(d/pd,(a.clientX+b.clientX)/2,(a.clientY+b.clientY)/2);pd=d}else if(pan){T.x=pan.tx+e.clientX-pan.x;T.y=pan.ty+e.clientY-pan.y;apply()}});
svg.addEventListener('pointerup',e=>{pts.delete(e.pointerId);pd=0;pan=null});
svg.addEventListener('dblclick',e=>{const w=toWorld(e.clientX,e.clientY);const n=addNote(w.x-75,w.y-42);sel=n.id;draw()});
svg.addEventListener('wheel',e=>{e.preventDefault();zoomBy(e.deltaY<0?1.1:0.91,e.clientX,e.clientY)},{passive:false});
function zoomBy(f,cx,cy){const r=svg.getBoundingClientRect();const k=Math.min(3,Math.max(.25,T.k*f));const px=cx-r.left,py=cy-r.top;T.x=px-(px-T.x)*(k/T.k);T.y=py-(py-T.y)*(k/T.k);T.k=k;apply()}
function fit(){if(!notes.length)return;const xs=notes.map(n=>n.x),ys=notes.map(n=>n.y),x2=notes.map(n=>n.x+n.w),y2=notes.map(n=>n.y+n.h);const minx=Math.min(...xs),miny=Math.min(...ys),maxx=Math.max(...x2),maxy=Math.max(...y2);const k=Math.min(2,.85*Math.min(W()/(maxx-minx),H()/(maxy-miny)));T.k=k;T.x=W()/2-k*(minx+maxx)/2;T.y=H()/2-k*(miny+maxy)/2;apply()}
function mini(){const m=document.getElementById('mini');if(!m)return;m.innerHTML=notes.map(n=>`<i style="left:${50+n.x/12}px;top:${35+n.y/12}px"></i>`).join('')}
document.getElementById('zin').onclick=()=>zoomBy(1.25,W()/2,H()/2);document.getElementById('zout').onclick=()=>zoomBy(.8,W()/2,H()/2);document.getElementById('fit').onclick=fit;document.getElementById('add').onclick=()=>{const w=toWorld(innerWidth/2,innerHeight/2);const n=addNote(w.x-75+Math.random()*40,w.y-42+Math.random()*40);sel=n.id;draw()};
document.querySelectorAll('[data-ws]').forEach(b=>b.onclick=()=>{notes=[];links=[];nid=1;seed(b.dataset.ws);document.getElementById('wsname').textContent=b.dataset.ws;document.getElementById('menu').classList.remove('on');fit()});
document.getElementById('wsbtn').onclick=()=>document.getElementById('menu').classList.toggle('on');
function seed(name){const a=addNote(0,0,name,0),b=addNote(260,-110,'Research',1),c=addNote(260,110,'Prototype',2),d=addNote(520,0,'Ship it',3);link(a.id,b.id);link(a.id,c.id);link(b.id,d.id);link(c.id,d.id)}
seed('Product vision');T={x:W()/2-300,y:H()/2-30,k:1};apply();fit();
'''
def page(title, css, body, theme_r):
    return f'''<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>NoteSphere — {title}</title><style>{css}</style></head><body>{body}<script>const THEME={{r:{theme_r}}};{ENGINE}</script></body></html>'''

BASE='''*{box-sizing:border-box;margin:0}html,body{height:100%;overflow:hidden;font-family:system-ui,sans-serif}svg{width:100%;height:100%;touch-action:none;display:block;position:absolute;inset:0}
#grid{position:absolute;inset:0}.edge{fill:none;stroke-width:2.5}.edge.tmp{stroke-dasharray:6 6}.node{cursor:grab}.ttl{font-weight:700;font-size:15px}.sub{font-size:11px}
#radial{position:fixed;width:0;height:0;z-index:20}#radial button{position:absolute;left:-34px;top:-34px;width:68px;height:68px;border-radius:50%;border:0;font-size:12px;opacity:0;transform:scale(.2);transition:all .22s cubic-bezier(.2,1.4,.4,1);cursor:pointer}#radial.open button{opacity:1}
.bar{position:fixed;z-index:10}.btn{border:0;cursor:pointer;font:inherit}#menu{display:none;position:fixed;z-index:15}#menu.on{display:block}#mini{position:fixed;right:12px;bottom:76px;width:130px;height:84px;overflow:hidden;z-index:9}#mini i{position:absolute;width:6px;height:4px;border-radius:1px}
@media(max-width:600px){#mini{display:none}.lab{display:none}}'''

# ---- A: Spatial Galaxy
CSS_A=BASE+'''
body{background:radial-gradient(ellipse at 30% 20%,#1a1f4d,#07081a 70%);color:#e8eaff}#grid{background-image:radial-gradient(circle,#ffffff22 1.2px,transparent 1.4px)}
.edge{stroke:url(#g);filter:drop-shadow(0 0 4px #7aa2ff)}.node .body{fill:#12173a;stroke:#5b6cff;stroke-width:1.5;filter:drop-shadow(0 0 10px #5b6cff66)}.node.c1 .body{stroke:#34d6c3}.node.c2 .body{stroke:#ff6fb1}.node.c3 .body{stroke:#ffc857}.node.sel .body{stroke-width:3;filter:drop-shadow(0 0 16px #8fa3ff)}.ttl{fill:#fff}.sub{fill:#8e95d6}.handle{fill:#8fa3ff;stroke:#fff;stroke-width:2}.rs{fill:#8fa3ff}
#radial button{background:#1b2060e6;color:#e8eaff;box-shadow:0 0 14px #5b6cff88;backdrop-filter:blur(6px)}
.bar.top{top:12px;left:12px;right:12px;display:flex;gap:8px;align-items:center}.pill{background:#141a4acc;backdrop-filter:blur(8px);border:1px solid #3a45a8;border-radius:22px;padding:9px 14px;color:#e8eaff}
.bar.bot{bottom:14px;left:50%;transform:translateX(-50%);display:flex;gap:6px}.btn.r{width:46px;height:46px;border-radius:50%;background:#2a34a0;color:#fff;font-size:18px;box-shadow:0 0 16px #5b6cff77}#zoom{align-self:center;padding:0 8px;font-size:13px}
#menu{top:60px;left:12px;background:#141a4af0;border:1px solid #3a45a8;border-radius:14px;padding:6px;min-width:200px}#menu button{display:block;width:100%;text-align:left;padding:11px 12px;background:none;color:#e8eaff;border-radius:9px}#menu button:hover{background:#2a34a0}#mini{background:#0b0e2bcc;border:1px solid #3a45a8;border-radius:10px}#mini i{background:#8fa3ff}'''
BODY_A='''<div id="grid"></div><svg id="cv"><defs><linearGradient id="g"><stop offset="0" stop-color="#7aa2ff"/><stop offset="1" stop-color="#34d6c3"/></linearGradient></defs><g id="world"><g id="edges"></g><g id="nodes"></g></g></svg>
<div class="bar top"><button class="btn pill" id="wsbtn">✦ <span id="wsname">Product vision</span> ▾</button><span style="flex:1"></span><span class="pill lab" id="sel">nothing selected</span><span class="pill">🔍</span></div>
<div id="menu"><button data-ws="Product vision">Product vision</button><button data-ws="Research map">Research map</button><button data-ws="Weekly plan">Weekly plan</button></div>
<div id="mini"></div><div class="bar bot"><button class="btn r" id="zout">−</button><span class="pill" id="zoom">100%</span><button class="btn r" id="zin">+</button><button class="btn r" id="fit">⤢</button><button class="btn r" id="add" style="background:#ff6fb1">＋</button></div>'''

# ---- B: Paper Universe
CSS_B=BASE+'''
body{background:#f4ecdc;color:#3b2f22;font-family:Georgia,'Times New Roman',serif}#grid{background-image:radial-gradient(circle,#b9a57e55 1px,transparent 1.3px);background-color:#f4ecdc}
.edge{stroke:#8a6d4b;stroke-width:2.2;stroke-linecap:round}.node .body{fill:#fffaf0;stroke:#d8c6a0;filter:drop-shadow(2px 4px 4px #6b4f2a44)}.node.c1 .body{fill:#e9f3d9}.node.c2 .body{fill:#fde2e0}.node.c3 .body{fill:#fff0b8}.node.sel .body{stroke:#b4551d;stroke-width:2.5}.ttl{fill:#3b2f22;font-family:Georgia,serif}.sub{fill:#9a8566;font-family:system-ui}.handle{fill:#b4551d;stroke:#fffaf0;stroke-width:2}.rs{fill:#b4551d}
#radial button{background:#fffaf0;color:#3b2f22;box-shadow:2px 3px 8px #6b4f2a55;border:1px solid #d8c6a0}
.bar.top{top:0;left:0;right:0;padding:10px 14px;display:flex;gap:10px;align-items:center;background:linear-gradient(#f4ecdc,#f4ecdc00)}.pill{background:#fffaf0;border:1px solid #d8c6a0;border-radius:6px;padding:9px 14px;box-shadow:1px 2px 4px #6b4f2a33;color:#3b2f22}
.bar.bot{left:12px;bottom:14px;display:flex;flex-direction:column;gap:6px}.btn.r{width:44px;height:44px;border-radius:8px;background:#fffaf0;border:1px solid #d8c6a0;box-shadow:1px 2px 4px #6b4f2a33;font-size:18px;color:#3b2f22}#add{background:#b4551d!important;color:#fff!important}#zoom{font-size:12px;text-align:center}
#menu{top:56px;left:14px;background:#fffaf0;border:1px solid #d8c6a0;border-radius:6px;padding:4px;min-width:190px;box-shadow:2px 4px 10px #6b4f2a44}#menu button{display:block;width:100%;text-align:left;padding:11px;background:none;color:#3b2f22;font-family:Georgia}#menu button:hover{background:#f4ecdc}#mini{background:#fffaf0;border:1px solid #d8c6a0;border-radius:4px}#mini i{background:#8a6d4b}'''
BODY_B=BODY_A.replace('<defs><linearGradient id="g"><stop offset="0" stop-color="#7aa2ff"/><stop offset="1" stop-color="#34d6c3"/></linearGradient></defs>','').replace('✦ ','📓 ').replace('class="bar bot"><button class="btn r" id="zout">−</button><span class="pill" id="zoom">100%</span><button class="btn r" id="zin">+</button>','class="bar bot"><button class="btn r" id="zin">+</button><span class="pill" id="zoom">100%</span><button class="btn r" id="zout">−</button>')

# ---- C: Precision Studio
CSS_C=BASE+'''
body{background:#f6f7f9;color:#1c2330;font-family:"Segoe UI",system-ui,sans-serif}#grid{background-image:linear-gradient(#d7dce4 1px,transparent 1px),linear-gradient(90deg,#d7dce4 1px,transparent 1px)}
.edge{stroke:#475569;stroke-width:1.6}.node .body{fill:#fff;stroke:#94a3b8;stroke-width:1}.node.c1 .body{stroke:#0f9d8a;stroke-width:1.6}.node.c2 .body{stroke:#d9480f;stroke-width:1.6}.node.c3 .body{stroke:#7048e8;stroke-width:1.6}.node.sel .body{stroke:#2563eb;stroke-width:2.2;stroke-dasharray:0}.ttl{fill:#0f172a;font-size:13px;font-weight:600}.sub{fill:#64748b;font-family:ui-monospace,monospace;font-size:10px}.handle{fill:#2563eb;stroke:#fff;stroke-width:2}.rs{fill:#2563eb;rx:1}
#radial button{background:#fff;color:#1c2330;border:1px solid #94a3b8;border-radius:10px;width:60px;height:44px;left:-30px;top:-22px;font-size:11px;box-shadow:0 2px 6px #0003}
.bar.top{top:0;left:0;right:0;height:46px;background:#fff;border-bottom:1px solid #cbd5e1;display:flex;gap:10px;align-items:center;padding:0 12px}.pill{background:#f1f5f9;border:1px solid #cbd5e1;border-radius:6px;padding:7px 12px;font-size:13px}
.bar.bot{right:12px;bottom:14px;display:flex;gap:0;border:1px solid #cbd5e1;border-radius:8px;overflow:hidden;background:#fff}.btn.r{width:44px;height:44px;background:#fff;border-right:1px solid #e2e8f0;font-size:17px;color:#1c2330}#add{background:#2563eb!important;color:#fff!important}#zoom{padding:0 10px;display:flex;align-items:center;font-family:ui-monospace,monospace;font-size:12px;border-right:1px solid #e2e8f0}
#menu{top:50px;left:10px;background:#fff;border:1px solid #cbd5e1;border-radius:8px;padding:4px;min-width:200px;box-shadow:0 8px 20px #0002}#menu button{display:block;width:100%;text-align:left;padding:10px;background:none;color:#1c2330;border-radius:5px}#menu button:hover{background:#eff6ff}#mini{background:#fff;border:1px solid #cbd5e1;border-radius:4px;bottom:70px}#mini i{background:#2563eb}'''
BODY_C=BODY_A.replace('<defs><linearGradient id="g"><stop offset="0" stop-color="#7aa2ff"/><stop offset="1" stop-color="#34d6c3"/></linearGradient></defs>','').replace('✦ ','▦ ').replace('<span class="pill">🔍</span>','<span class="pill">⌕ Search</span>')
for name,css,body,r in [("A_spatial_galaxy",CSS_A,BODY_A,18),("B_paper_universe",CSS_B,BODY_B,6),("C_precision_studio",CSS_C,BODY_C,3)]:
    open(f"prototypes/{name}.html","w").write(page(name,css,body,r))
print("ok")

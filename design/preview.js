/* Portable design simulation of the same fixed-length bridge rules. Native state is BridgePuzzle.kt. */
window.addEventListener('DOMContentLoaded', async function () {
  const levels = (await (await fetch('assets/gardens.json')).json()).levels;
  const byId = function (id) { return document.getElementById(id); };
  let current = 0, positions = [], player = 0, moves = 0, held = null, origin = null, history = [], hint = null, hints = 0;
  let drag = null, dragPoint = null, notice = '';
  const completed = new Set(JSON.parse(localStorage.getItem('glow-preview-bridge-completed') || '[]'));
  const best = JSON.parse(localStorage.getItem('glow-preview-bridge-best') || '{}');
  const level = function () { return levels[current]; };
  function reachable(p, root) {
    const found = new Set([root]), queue = [root];
    while (queue.length) {
      const node = queue.shift();
      p.forEach(function (f) {
        if (f < 0) return;
        const field = level().fields[f];
        const next = field.a === node ? field.b : field.b === node ? field.a : -1;
        if (next >= 0 && !found.has(next)) { found.add(next); queue.push(next); }
      });
    }
    return found;
  }
  function valid(p, root, bridge) {
    const lit = reachable(p,root), occupied = new Set(p.filter(function (f) { return f >= 0; }));
    return level().fields.filter(function (f) {
      return f.length === level().bridges[bridge].length && !occupied.has(f.id) &&
        !f.conflicts.some(function (id) { return occupied.has(id); }) && (lit.has(f.a) || lit.has(f.b));
    }).map(function (f) { return f.id; });
  }
  function complete() { const lit = reachable(positions,player); return level().goalNodes.every(function (n) { return lit.has(n); }); }
  function snapshot() { return {positions:positions.slice(),player:player,moves:moves}; }
  function restore(s) { positions=s.positions.slice(); player=s.player; moves=s.moves; held=null; origin=null; hint=null; dragPoint=null; }
  function select(index) {
    current=index; positions=level().bridges.map(function (b) { return b.initialField; }); player=level().startNode;
    held=null; origin=null; history=[]; moves=0; hint=null; hints=0; notice=''; dragPoint=null;
    byId('gardens-page').hidden=true; byId('play-page').hidden=false; render();
  }
  function moveLight(node) {
    if (complete() || !reachable(positions,player).has(node)) return;
    player=node; notice='Light moved. Lift a glowing bridge handle.'; render();
  }
  function pick(bridge, force) {
    if (held !== null || complete()) return;
    const field=level().fields[positions[bridge]], lit=reachable(positions,player);
    if (!lit.has(field.a) && !lit.has(field.b)) return;
    origin=snapshot();
    let anchor=force;
    if (anchor === undefined) {
      if (current===0 && moves===0 && player===level().startNode) {
        anchor=level().nodes[field.a].x>level().nodes[field.b].x?field.a:field.b;
      } else anchor=player===field.a||player===field.b?player:field.a;
    }
    player=anchor; positions[bridge]=-1; held=bridge; notice='Bridge lifted. Drag onto a green guide, or tap the guide.'; render();
  }
  function place(fieldId) {
    if (held===null || valid(positions,player,held).indexOf(fieldId)<0) return;
    const field=level().fields[fieldId], lit=reachable(positions,player);
    history.push(origin); positions[held]=fieldId;
    player=!lit.has(field.a)?field.a:!lit.has(field.b)?field.b:field.a;
    moves++; held=null; origin=null; hint=null; dragPoint=null; notice='Bridge landed. The light can reach new stones.'; render();
  }
  function putBack() { if(origin){restore(origin);notice='Bridge put back.';render();} }
  function points() {
    const ns=level().nodes,xs=ns.map(function(n){return n.x;}),ys=ns.map(function(n){return n.y;});
    const lowX=Math.min.apply(null,xs),highX=Math.max.apply(null,xs),lowY=Math.min.apply(null,ys),highY=Math.max.apply(null,ys);
    const pitch=Math.min(highX>lowX?0.52/(highX-lowX):0.14,highY>lowY?0.40/(highY-lowY):0.14,0.14);
    return ns.map(function(n){return [720+(n.x-(lowX+highX)/2)*pitch*920,520-(n.y-(lowY+highY)/2)*pitch*920];});
  }
  function solve() {
    const ls=level(), grouped={}; ls.bridges.forEach(function(b){(grouped[b.length]||(grouped[b.length]=[])).push(b.id);});
    function key(p,r){return Object.keys(grouped).sort(function(a,b){return a-b;}).flatMap(function(k){return grouped[k].map(function(i){return p[i];}).sort(function(a,b){return a-b;});}).join(',')+'@'+Math.min.apply(null,Array.from(reachable(p,r)));}
    const first=key(positions,player), queue=[first], states=new Map([[first,{p:positions.slice(),r:player}]]), prev=new Map([[first,null]]);
    let head=0;
    while(head<queue.length && head<100000){
      const k=queue[head++],s=states.get(k),lit=reachable(s.p,s.r);
      if(ls.goalNodes.every(function(n){return lit.has(n);})){
        const plan=[];let c=k;while(prev.get(c)){const x=prev.get(c);plan.push(x.move);c=x.parent;}return plan.reverse();
      }
      function offer(b,a,f,p){const updated=p.slice();updated[b]=f;const r=ls.fields[f].a,nk=key(updated,r);if(!prev.has(nk)){prev.set(nk,{parent:k,move:{bridge:b,anchor:a,field:f}});states.set(nk,{p:updated,r:r});queue.push(nk);}}
      const h=s.p.indexOf(-1);
      if(h>=0){valid(s.p,s.r,h).forEach(function(f){offer(h,s.r,f,s.p);});}
      else s.p.forEach(function(f,b){
        const field=ls.fields[f];if(!lit.has(field.a)&&!lit.has(field.b))return;
        const lifted=s.p.slice();lifted[b]=-1;
        [field.a,field.b].forEach(function(a){valid(lifted,a,b).filter(function(dest){return dest!==f;}).forEach(function(dest){offer(b,a,dest,lifted);});});
      });
    }
    return [];
  }
  function setText(id,text){byId(id).setAttribute('text',text);}
  function render() {
    const ls=level(), lit=reachable(positions,player), done=complete(), pts=points();
    setText('level-name',ls.name);
    setText('progress-text','Garden '+ls.id+' of 20 · '+moves+' bridge '+(moves===1?'move':'moves')+' · '+(done?'1':'0')+' of 1 flowers');
    setText('instruction',done?'The light has reached the flower. Your garden is in bloom.':held!==null?'Drag the lifted bridge onto a green landing guide, or tap a green guide. Its length stays the same.':moves===0&&player===ls.startNode?ls.instruction:'Tap a glowing stone to choose a hinge. Lift a bright bridge handle and span a matching gap.');
    setText('notice',notice||'Only connected stones and bridges glow. Take your time.');
    byId('undo').toggleAttribute('disabled',held===null&&!history.length);
    byId('hint').toggleAttribute('disabled',done);
    byId('put-back').hidden=held===null;byId('next').hidden=!done;byId('garden-bloom').hidden=true;
    byId('next').querySelector('sui-text').setAttribute('text',current+1<levels.length?'Next garden':'All gardens');
    const stars=moves<=ls.referenceMoves&&hints===0?3:moves<=ls.referenceMoves*2&&hints<=2?2:1;
    byId('rating').hidden=!done;setText('rating',stars+' of 3 stars');
    let svg='<svg viewBox="0 0 1440 1040" role="group" aria-label="Fixed stones and movable bridges">';
    if(held!==null)valid(positions,player,held).filter(function(f){return f!==origin.positions[held];}).forEach(function(id){
      const f=ls.fields[id],a=pts[f.a],b=pts[f.b],color=hint&&hint.field===id?'#ffd34c':'#52ead3';
      svg+='<g class="piece landing-piece" data-slot="'+id+'" role="button" tabindex="0" aria-label="Land bridge on matching gap '+f.length+'"><path d="M'+a[0]+' '+a[1]+' L'+b[0]+' '+b[1]+'" stroke="'+color+'" stroke-width="7" stroke-dasharray="14 8"/><circle cx="'+(a[0]+b[0])/2+'" cy="'+(a[1]+b[1])/2+'" r="18" fill="'+color+'"/></g>';
    });
    ls.bridges.forEach(function(bridge){
      const lifted=held===bridge.id, f=ls.fields[lifted?origin.positions[bridge.id]:positions[bridge.id]],a=pts[f.a],b=pts[f.b];
      const dy=lifted?-65:0, powered=lifted||lit.has(f.a)||lit.has(f.b), color=hint&&hint.bridge===bridge.id?'#ffd34c':powered?'#c4ffe0':'#44584b';
      const cx=dragPoint&&lifted?dragPoint[0]:(a[0]+b[0])/2,cy=dragPoint&&lifted?dragPoint[1]:(a[1]+b[1])/2+dy;
      const dx=dragPoint&&lifted?cx-(a[0]+b[0])/2:0,extraY=dragPoint&&lifted?cy-(a[1]+b[1])/2:dy;
      svg+='<g class="piece bridge-piece" data-bridge="'+bridge.id+'" role="button" tabindex="0" aria-label="Lift bridge '+(bridge.id+1)+', length '+bridge.length+'"><path d="M'+(a[0]+dx)+' '+(a[1]+extraY)+' L'+(b[0]+dx)+' '+(b[1]+extraY)+'" stroke="#a37845" stroke-width="24" stroke-linecap="round"/><path d="M'+(a[0]+dx)+' '+(a[1]+extraY)+' L'+(b[0]+dx)+' '+(b[1]+extraY)+'" stroke="'+color+'" stroke-width="8"/><path d="M'+cx+' '+cy+' L'+cx+' '+(cy-40)+'" stroke="#a37845" stroke-width="7"/><circle cx="'+cx+'" cy="'+(cy-40)+'" r="27" fill="'+color+'" stroke="#ad8b55" stroke-width="4"/></g>';
    });
    ls.nodes.forEach(function(node){
      const p=pts[node.id], color=lit.has(node.id)?'#c4ffe0':'#4d6354', ring=hint&&hint.anchor===node.id?'#ffd34c':player===node.id?'#fff18f':'#b6925a';
      svg+='<g class="piece stone-piece" data-node="'+node.id+'" role="button" tabindex="0" aria-label="Move light to stone '+(node.id+1)+'"><circle cx="'+p[0]+'" cy="'+p[1]+'" r="30" fill="#8c6839" stroke="'+ring+'" stroke-width="5"/><circle cx="'+p[0]+'" cy="'+p[1]+'" r="23" fill="'+color+'"/>';
      if(player===node.id)svg+='<circle cx="'+p[0]+'" cy="'+(p[1]-15)+'" r="12" fill="#fff18f"/>';
      if(node.goal){svg+='<path d="M'+p[0]+' '+p[1]+' v-58" stroke="#3b7440" stroke-width="7"/>';for(let k=0;k<6;k++){const angle=k*Math.PI/3;svg+='<ellipse cx="'+(p[0]+Math.cos(angle)*(done?18:4))+'" cy="'+(p[1]-62+Math.sin(angle)*(done?18:4))+'" rx="'+(done?14:5)+'" ry="'+(done?9:4)+'" fill="#fff2c9"/>';}svg+='<circle cx="'+p[0]+'" cy="'+(p[1]-62)+'" r="8" fill="#e7ba4b"/>';}
      svg+='</g>';
    });
    svg+='</svg>';byId('board').innerHTML=svg;
    byId('board').querySelectorAll('[data-node]').forEach(function(el){el.addEventListener('click',function(){moveLight(Number(el.dataset.node));});el.addEventListener('keydown',function(e){if(e.key==='Enter'||e.key===' '){e.preventDefault();moveLight(Number(el.dataset.node));}});});
    byId('board').querySelectorAll('[data-slot]').forEach(function(el){el.addEventListener('click',function(){place(Number(el.dataset.slot));});el.addEventListener('keydown',function(e){if(e.key==='Enter'||e.key===' '){e.preventDefault();place(Number(el.dataset.slot));}});});
    byId('board').querySelectorAll('[data-bridge]').forEach(function(el){el.addEventListener('click',function(){pick(Number(el.dataset.bridge));});el.addEventListener('keydown',function(e){if(e.key==='Enter'||e.key===' '){e.preventDefault();pick(Number(el.dataset.bridge));}});});
    if(done){completed.add(ls.id);best[ls.id]=Math.max(best[ls.id]||0,stars);localStorage.setItem('glow-preview-bridge-completed',JSON.stringify(Array.from(completed)));localStorage.setItem('glow-preview-bridge-best',JSON.stringify(best));}
  }
  function showGardens(){
    byId('play-page').hidden=true;byId('gardens-page').hidden=false;setText('collection-progress',completed.size+' of 20 gardens in bloom');
    const list=byId('garden-list');list.replaceChildren();
    levels.forEach(function(ls,index){
      const button=document.createElement('sui-button');button.setAttribute('size','regular');button.setAttribute('container-color','var(--r-fill-tertiary)');button.setAttribute('content-color','var(--r-label-primary)');button.setAttribute('action','playGarden'+ls.id);
      button.innerHTML='<div class="garden-choice"><sui-text text="'+String(ls.id).padStart(2,'0')+' · '+ls.name+'"></sui-text><sui-text text="'+(completed.has(ls.id)?'In bloom':'Play garden')+'" text-style="bodySmall"></sui-text>'+(completed.has(ls.id)?'<sui-text text="Best: '+best[ls.id]+' of 3 stars" text-style="bodySmall"></sui-text>':'')+'</div>';
      button.addEventListener('click-action',function(){select(index);});list.append(button);
    });
  }
  byId('gardens').addEventListener('click-action',showGardens);
  byId('back').addEventListener('click-action',function(){byId('play-page').hidden=false;byId('gardens-page').hidden=true;render();});
  byId('undo').addEventListener('click-action',function(){if(held!==null){putBack();}else if(history.length){restore(history.pop());render();}});
  byId('reset').addEventListener('click-action',function(){select(current);});
  byId('put-back').addEventListener('click-action',putBack);
  byId('hint').addEventListener('click-action',function(){hint=solve()[0]||null;if(hint){hints++;notice=held===null?'Move the light to the amber stone, then lift the amber bridge.':'Land the bridge on the amber guide.';}render();});
  byId('next').addEventListener('click-action',function(){current+1<levels.length?select(current+1):showGardens();});
  select(0);
  const fixture=new URLSearchParams(location.search).get('state');
  if(fixture==='hint'){hint=solve()[0];hints=1;notice='Move the light to the amber stone, then lift the amber bridge.';render();}
  if(fixture==='held'){pick(0);}
  if(fixture==='large'||fixture==='last-solved')select(19);
  if(fixture==='solved'||fixture==='last-solved')level().solution.forEach(function(step){moveLight(step.anchor);pick(step.bridge,step.anchor);place(step.field);});
  if(fixture==='gardens')showGardens();
  window.glowDesign={levels:levels,select:select,pick:pick,place:place,moveLight:moveLight,reachable:reachable,solve:solve,get moves(){return moves;},get positions(){return positions.slice();}};
});


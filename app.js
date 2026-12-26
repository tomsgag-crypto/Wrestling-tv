var META='https://github.com/tomsgag-crypto/Wrestling-tv/releases/download/purchases-meta/purchases.json';
var GENRES=[['Action',28],['Adventure',12],['Animation',16],['Comedy',35],['Crime',80],['Documentary',99],['Drama',18],['Family',10751],['Fantasy',14],['History',36],['Horror',27],['Music',10402],['Mystery',9648],['Romance',10749],['Sci-Fi',878],['Thriller',53],['War',10752],['Western',37]];
var view=document.getElementById('view'),films=[],grid=[],r=0,c=0,stack=[],typing=null,ytId=null,toastTimer,lit=null,stw=store('stw')||[],lists=store('lists')||[];
var toast=el('div','','',document.body);toast.id='toast';
function store(k,v){try{if(v===undefined)return JSON.parse(localStorage.getItem(k));localStorage.setItem(k,JSON.stringify(v))}catch(e){return null}}
function el(tag,cls,html,parent){var e=document.createElement(tag);e.className=cls||'';e.innerHTML=html||'';(parent||view).appendChild(e);return e}
function esc(s){return String(s==null?'':s).replace(/[&<>"]/g,function(x){return{'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[x]})}
function say(t){toast.textContent=t;toast.style.display='block';clearTimeout(toastTimer);toastTimer=setTimeout(function(){toast.style.display='none'},6000)}
function key_(t){return String(t).replace(/^[^A-Za-z0-9]+/,'').replace(/^(the|a|an)\s+/i,'').toLowerCase()}

/* ---- the film list ---- */
function build(m){var had={};films=Object.keys(m).map(function(id){var x=m[id];if(!x.t||x.dup||x.x||(x.tm&&had[x.tm]))return null;if(x.tm)had[x.tm]=1;
    return{id:id,t:x.t,sort:key_(x.t),y:x.y||'',r:x.r||0,g:x.g||[],k:x.k||[],o:x.o||'',mn:x.mn||0,rd:x.rd||'',d:x.d||'',a:x.a||0,cr:[].concat(x.cr||[]),ca:[].concat(x.ca||[]),
      p:x.p?'https://image.tmdb.org/t/p/w342'+x.p:'https://i.ytimg.com/vi/'+id+'/hqdefault.jpg'}}).filter(Boolean);
  films.sort(function(a,b){return a.sort.localeCompare(b.sort,'en',{numeric:true})})}
function load(){view.innerHTML='<div class="center">Loading your films…</div>';
  var x=new XMLHttpRequest();x.open('GET',META+'?t='+Math.floor(Date.now()/3600000));x.timeout=40000;
  function fail(){var old=store('films');if(old){films=old;start()}else view.innerHTML='<div class="center">Couldn’t load your films.<br>Check the internet connection and open the app again.</div>'}
  x.onload=function(){try{var j=JSON.parse(x.responseText);build(j.m);if(j.stw){stw=j.stw;store('stw',stw)}}catch(e){return fail()}if(!films.length)return fail();store('films',films);start()};
  x.onerror=x.ontimeout=fail;x.send()}

/* ---- moving around: every row remembers where you were ---- */
function focus(){if(lit){lit.classList.remove('focus');lit=null}
  if(!grid.length)return;r=Math.max(0,Math.min(r,grid.length-1));c=Math.max(0,Math.min(c,grid[r].length-1));var e=grid[r][c].el,box=e.parentNode;lit=e;e.classList.add('focus');
  var left=e.offsetLeft-box.offsetLeft;if(left<box.scrollLeft+4)box.scrollLeft=Math.max(0,left-4);if(left+e.offsetWidth>box.scrollLeft+box.clientWidth)box.scrollLeft=left+e.offsetWidth-box.clientWidth+14;
  view.scrollTop=0;var bottom=e.getBoundingClientRect().bottom;if(bottom>1050)view.scrollTop=bottom-1010+(e.offsetHeight>300?0:40)}
function move(d){var to=r+d;if(to<0||to>=grid.length)return;grid[r].pos=c;var across=grid[r].tiles&&grid[to].tiles;r=to;c=across?c:grid[r].pos||0;focus()}
function open_(fn){if(stack.length){var s=stack[stack.length-1];s.r=r;s.c=c;s.mem=grid.map(function(x){return x.pos})}stack.push({fn:fn});draw()}
function draw(){var s=stack[stack.length-1];view.innerHTML='';view.scrollTop=0;grid=[];r=0;c=0;s.fn(s);
  if(s.mem){s.mem.forEach(function(v,i){if(grid[i])grid[i].pos=v});r=s.r;c=s.c}focus()}
function back(){if(stack.length<2){try{tizen.application.getCurrentApplication().exit()}catch(e){}return}stack.pop();draw()}

/* ---- pictures load only when they are about to be seen ---- */
var seen=window.IntersectionObserver?new IntersectionObserver(function(list){list.forEach(function(x){if(x.isIntersecting){x.target.style.backgroundImage='url("'+x.target.getAttribute('data-src')+'")';seen.unobserve(x.target)}})},{rootMargin:'400px'}):null;
function lazy(e,src){e.setAttribute('data-src',src);if(seen)seen.observe(e);else e.style.backgroundImage='url("'+src+'")'}
function row(items,cls){if(!items.length)return;var box=el('div','row '+(cls||''));grid.push(items.map(function(i){var e=el('div',i.cls||'',i.html,box);if(i.pic)lazy(i.cls==='card'?e.firstChild:e,i.pic);return{el:e,go:i.go}}))}
function cards(list){return list.map(function(f){return{cls:'card',html:'<div class="pic"></div><span>'+esc(f.t)+'</span>',pic:f.p,go:function(){open_(function(){detail(f)})}}})}
function titled(name,list,all){if(!list.length)return;el('h2','',esc(name));var cells=cards(list.slice(0,60));
  if(all)cells.push({cls:'card all',html:'<div class="pic">See all<br>'+list.length+' ›</div><span>'+esc(name)+'</span>',go:all});row(cells)}

/* ---- screens ---- */
function nav(){row([['Home',function(){stack=[];open_(home)}],['A–Z',function(){open_(az)}],['Genres',function(){open_(genres)}],['My Lists',function(){open_(myLists)}],['Search',function(){open_(search)}],['Surprise me',function(){open_(function(s){s.pick=s.pick||films[Math.floor(Math.random()*films.length)];detail(s.pick)})}]]
  .map(function(b){return{html:b[0],go:b[1]}}),'nav')}
function by(fn){return films.slice().sort(fn)}
function newest(){var now=new Date(),from=new Date(now-365*864e5).toISOString().slice(0,10),to=now.toISOString().slice(0,10);
  return films.filter(function(f){return f.rd>=from&&f.rd<=to}).sort(function(a,b){return b.rd.localeCompare(a.rd)})}
function shuffled(list,seed){return list.map(function(f){seed=(seed*9301+49297)%233280;return[seed,f]}).sort(function(a,b){return a[0]-b[0]}).map(function(x){return x[1]})}
function home(){nav();var day=Math.floor(Date.now()/864e5);
  el('h2','','Tonight’s picks');row(shuffled(films.filter(function(f){return f.r>=7}),day%233280).slice(0,12).map(function(f){return{cls:'big',
    html:'<div class="shade"><h3>'+esc(f.t)+'</h3><small>'+esc([f.y,f.r?'★ '+f.r:''].filter(Boolean).join('  •  '))+'</small></div>',pic:'https://i.ytimg.com/vi/'+f.id+'/hqdefault.jpg',go:function(){open_(function(){detail(f)})}}}));
  titled('Still to Watch',stillToWatch(),function(){open_(stwPage)});
  lists.forEach(function(l){titled(l.name,listFilms(l),function(){open_(function(){listPage(l)})})});
  titled('New releases',newest());
  titled('Recently added',by(function(a,b){return b.d.localeCompare(a.d)||b.a-a.a}));
  titled('Best rated',by(function(a,b){return b.r-a.r}));
  GENRES.forEach(function(g){titled(g[0],shuffled(inGenre(g),(day+g[1])%233280),function(){open_(function(){genrePage(g)})})});
  [1970,1980,1990,2000,2010,2020].forEach(function(d){titled(d+'s',by(function(a,b){return b.r-a.r}).filter(function(f){return+f.y>=d&&+f.y<d+10}))})}
function letter(f){var x=f.sort.charAt(0).toUpperCase();return/[A-Z]/.test(x)?x:'#'}
function gridRows(list){for(var i=0;i<list.length;i+=8){row(cards(list.slice(i,i+8)));grid[grid.length-1].tiles=true}}

/* ---- genres, A–Z ---- */
function inGenre(g){return films.filter(function(f){return f.g.indexOf(g[1])>=0})}
function genres(){el('h1','','Genres');var have=GENRES.filter(function(g){return inGenre(g).length});
  for(var i=0;i<have.length;i+=5){row(have.slice(i,i+5).map(function(g){return{cls:'tile',html:'<b>'+esc(g[0])+'</b><small>'+inGenre(g).length+' films</small>',go:function(){open_(function(){genrePage(g)})}}}));grid[grid.length-1].tiles=true}}
function genrePage(g){var list=inGenre(g),letters=[],first={};el('h1','',esc(g[0])+'  ('+list.length+')');
  list.forEach(function(f,i){var l=letter(f);if(first[l]==null){first[l]=i;letters.push(l)}});
  row(letters.map(function(l){return{html:l,go:function(){r=1+Math.floor(first[l]/8);c=first[l]%8;focus()}}}),'letters');
  gridRows(list)}

/* ---- Still to Watch (from YouTube) and your own lists ---- */
var byId=null;
function film(id,title){if(!byId){byId={};films.forEach(function(f){byId[f.id]=f})}
  return byId[id]||(title?{id:id,t:title,sort:key_(title),y:'',r:0,g:[],k:[],o:'',mn:0,rd:'',d:'',a:0,cr:[],ca:[],p:'https://i.ytimg.com/vi/'+id+'/hqdefault.jpg'}:null)}
function stillToWatch(){return stw.map(function(x){return film(x[0],x[1])}).filter(Boolean)}
function listFilms(l){return l.ids.map(function(id){return film(id)}).filter(Boolean)}
function saveLists(){store('lists',lists)}
function redraw(){var s=stack[stack.length-1],at=r,col=c,mem=grid.map(function(x){return x.pos});draw();mem.forEach(function(v,i){if(grid[i])grid[i].pos=v});r=at;c=col;focus()}
function ask(title,value,done){view.innerHTML='<h1>'+esc(title)+'</h1>';grid=[];var i=el('input');i.value=value||'';i.focus();
  typing=function(ok){typing=null;var v=i.value.trim();i.blur();done(ok&&v?v:null)}}
function newList(then){ask('Name your new list','',function(n){if(n){var l=lists.filter(function(x){return x.name.toLowerCase()===n.toLowerCase()})[0];
    if(!l){l={name:n,ids:[]};lists.push(l)}if(then)then(l);saveLists()}draw()})}
function chooseList(f){el('h1','','Add “'+esc(f.t)+'” to…');
  lists.forEach(function(l){var has=l.ids.indexOf(f.id)>=0;
    row([{html:(has?'✓ ':'+ ')+esc(l.name),go:function(){if(has)l.ids.splice(l.ids.indexOf(f.id),1);else l.ids.unshift(f.id);saveLists();redraw()}}],'btns')});
  row([{html:'New list…',go:function(){newList(function(l){if(l.ids.indexOf(f.id)<0)l.ids.unshift(f.id)})}}],'btns');
  el('div','meta','Press Back when you’re done.')}
function myLists(){el('h1','','My Lists');row([{html:'New list…',go:function(){newList()}}],'btns');
  var w=stillToWatch();if(w.length)titled('Still to Watch (YouTube)',w,function(){open_(stwPage)});else el('div','meta','Still to Watch will appear after the next daily update.');
  lists.forEach(function(l){var go=function(){open_(function(){listPage(l)})},list=listFilms(l);
    if(list.length)titled(l.name,list,go);else{el('h2','',esc(l.name));row([{html:'Empty – open list',go:go}],'btns')}})}
function stwPage(){var w=stillToWatch();el('h1','','Still to Watch  ('+w.length+')');el('div','meta','In the same order as your YouTube playlist.');gridRows(w)}
function listPage(l){var list=listFilms(l).sort(function(a,b){return a.sort.localeCompare(b.sort,'en',{numeric:true})});el('h1','',esc(l.name)+'  ('+list.length+')');
  row([{html:'Rename',go:function(){ask('Rename list',l.name,function(n){if(n){l.name=n;saveLists()}draw()})}},
    {html:'Delete list',go:function(){var s=stack[stack.length-1];if(!s.sure){s.sure=true;say('Press Delete list again to delete it.');return}lists.splice(lists.indexOf(l),1);saveLists();back()}}],'btns');
  if(!list.length)el('div','meta','Open any film and choose “Add to list”.');gridRows(list)}
function az(s){s.letter=s.letter||'A';
  var all='#ABCDEFGHIJKLMNOPQRSTUVWXYZ'.split('');
  row(all.map(function(l){return{html:l,go:function(){s.letter=l;s.mem=null;draw();r=0;c=all.indexOf(l);focus()}}}),'letters');
  var list=films.filter(function(f){return letter(f)===s.letter});el('h2','',s.letter+'  ('+list.length+')');gridRows(list)}
function search(s){el('h1','','Search your films');
  row([{html:s.q?'Search: '+esc(s.q):'Type a title, actor or subject',go:function(){
    view.innerHTML='<h1>Search your films</h1>';var i=el('input');i.value=s.q||'';i.focus();
    typing=function(ok){typing=null;i.blur();if(ok){s.q=i.value.trim();s.mem=null}draw()}}}],'btns');
  if(!s.q)return;var q=s.q.toLowerCase(),list=films.filter(function(f){return[f.t].concat(f.ca,f.cr,f.k).join('|').toLowerCase().indexOf(q)>=0});
  el('h2','',list.length?list.length+' found':'Nothing found');gridRows(list.slice(0,160))}
function like(f){return films.filter(function(x){return x!==f}).map(function(x){var n=0;
    x.g.forEach(function(g){if(f.g.indexOf(g)>=0)n+=2});x.k.forEach(function(k){if(f.k.indexOf(k)>=0)n+=3});x.cr.forEach(function(p){if(f.cr.indexOf(p)>=0)n+=5});
    x.ca.forEach(function(p){if(f.ca.indexOf(p)>=0)n+=3});return[n,x]}).filter(function(a){return a[0]>3}).sort(function(a,b){return b[0]-a[0]||b[1].r-a[1].r}).slice(0,30).map(function(a){return a[1]})}

/* ---- playing in the TV's YouTube app: several ways, because TVs differ ---- */
var WAYS=[function(v){return['view','https://www.youtube.com/watch?v='+v,null]},
  function(v){return['default',null,JSON.stringify({values:'v='+v})]},
  function(v){return['view',null,'v='+v]},
  function(v){return['view',null,JSON.stringify({values:'v='+v})]}];
function way(){return(store('way')||1)%WAYS.length}
function play(f){var w=WAYS[way()](f.id),ids=[ytId,'9Ur5IzDKqV.TizenYouTube','111299001912'].filter(Boolean),i=0;
  say('Opening '+f.t+' in YouTube (way '+(way()+1)+')…');
  (function next(){if(i>=ids.length){say('The TV wouldn’t open YouTube. Try “Play another way”.');return}var id=ids[i++];
    try{var data=w[2]?[new tizen.ApplicationControlData('PAYLOAD',[w[2]])]:[];
      tizen.application.launchAppControl(new tizen.ApplicationControl('http://tizen.org/appcontrol/operation/'+w[0],w[1],null,null,data),id,function(){},next)}catch(e){next()}})()}
function detail(f){var bg=el('div','backdrop');bg.style.backgroundImage='url("https://i.ytimg.com/vi/'+f.id+'/hqdefault.jpg")';
  el('h1','',esc(f.t));el('div','meta',esc([f.y,f.mn?Math.floor(f.mn/60)+'h '+(f.mn%60)+'m':'',f.r?'★ '+f.r:'',GENRES.filter(function(g){return f.g.indexOf(g[1])>=0}).map(function(g){return g[0]}).join(', ')].filter(Boolean).join('  •  ')));
  el('p','about',esc(f.o));if(f.ca.length)el('div','meta','With '+esc(f.ca.slice(0,5).join(', ')));if(f.cr.length)el('div','meta','Directed by '+esc(f.cr.slice(0,2).join(', ')));
  row([{html:'▶ Play',go:function(){play(f)}},{html:'Play another way',go:function(){store('way',way()+1);play(f)}},{html:'+ Add to list',go:function(){open_(function(){chooseList(f)})}}],'btns');
  titled('More like this',like(f))}
function start(){stack=[];open_(home)}

document.addEventListener('keydown',function(e){var k=e.keyCode;
  if(typing){if(k===13||k===65376){e.preventDefault();typing(true)}else if(k===10009||k===65385){e.preventDefault();typing(false)}return}
  if(k===10009||k===27){e.preventDefault();back();return}
  if(!grid.length)return;
  if(k===37){c--;focus()}else if(k===39){c++;focus()}else if(k===38){move(-1)}else if(k===40){move(1)}else if(k===13){grid[r][c].go()}else return;e.preventDefault()});
try{tizen.application.getAppsInfo(function(list){list.forEach(function(a){if(/^youtube$/i.test(a.name))ytId=a.id})},function(){})}catch(e){}
load();

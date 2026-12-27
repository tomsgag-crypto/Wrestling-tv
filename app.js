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
    return{id:id,t:x.t,sort:key_(x.t),y:x.y||'',r:x.r||0,g:x.g||[],k:x.k||[],o:x.o||'',mn:x.mn||0,rd:x.rd||'',d:x.d||'',a:x.a||0,cert:x.cr||'',set:x.c?x.c[0]:0,setName:x.c?x.c[1]:'',
      p:x.p?'https://image.tmdb.org/t/p/w342'+x.p:'https://i.ytimg.com/vi/'+id+'/hqdefault.jpg'}}).filter(Boolean);
  films.sort(function(a,b){return a.sort.localeCompare(b.sort,'en',{numeric:true})})}
function load(){view.innerHTML='<div class="center">Loading your films…</div>';
  var x=new XMLHttpRequest();x.open('GET',META+'?t='+Math.floor(Date.now()/3600000));x.timeout=40000;
  function fail(){var old=store('films');if(old){films=old;start()}else view.innerHTML='<div class="center">Couldn’t load your films.<br>Check the internet connection and open the app again.</div>'}
  x.onload=function(){try{var j=JSON.parse(x.responseText);build(j.m);if(j.stw){stw=j.stw;store('stw',stw)}}catch(e){return fail()}if(!films.length)return fail();store('films',films);start()};
  x.onerror=x.ontimeout=fail;x.send()}

/* ---- moving around: every row remembers where you were ---- */
function focus(){if(lit){lit.classList.remove('focus');lit=null}
  if(!grid.length)return;r=Math.max(0,Math.min(r,grid.length-1));c=Math.max(0,Math.min(c,grid[r].length-1));var e=grid[r][c].el,box=e.parentNode;lit=e;e.classList.add('focus');if(e._film)showSpot(spotOf(e._film));
  var left=e.offsetLeft-box.offsetLeft;if(left<box.scrollLeft+4)box.scrollLeft=Math.max(0,left-4);if(left+e.offsetWidth>box.scrollLeft+box.clientWidth)box.scrollLeft=left+e.offsetWidth-box.clientWidth+14;
  view.scrollTop=0;var bottom=e.getBoundingClientRect().bottom;if(box.className.indexOf('head')>=0){if(bottom>600)view.scrollTop=bottom-600}else if(bottom>1050)view.scrollTop=bottom-1010+(e.offsetHeight>300?0:40)}
function move(d){var to=r+d;if(guide&&to>=grid.length){enterGuide();return}if(grid[to]&&grid[to].skip)to+=d;if(to<0||to>=grid.length)return;grid[r].pos=c;var across=grid[r].tiles&&grid[to].tiles;r=to;c=across?c:grid[r].pos||0;focus()}
function open_(fn){if(stack.length){var s=stack[stack.length-1];s.r=r;s.c=c;s.mem=grid.map(function(x){return x.pos})}stack.push({fn:fn});draw()}
function draw(){var s=stack[stack.length-1];view.innerHTML='';view.scrollTop=0;grid=[];r=0;c=0;guide=null;nav(s);if(grid[0])grid[0].pos=Math.max(0,TABS.map(function(t){return t[1]}).indexOf(s.fn));s.fn(s);r=grid.length>1?1:0;if(grid[r]&&grid[r].skip)r++;
  if(s.mem){s.mem.forEach(function(v,i){if(grid[i])grid[i].pos=v});r=s.r;c=s.c}
  var first=HERO[look()]&&!s.nospot&&view.querySelector('.card');document.body.classList.toggle('spot',!!first);if(first){spotKey=null;showSpot(spotOf((first._film||view.querySelector('.big')._film)))}focus()}
/* Back on Home goes to the top menu first, then asks before closing */
var leaving=null;
function back(){if(stack.length>1){stack.pop();draw();return}
  if(r>0){r=0;c=0;grid[0].pos=0;focus();return}
  askLeave()}
function askLeave(){var box=el('div','',"<div><h2>Are you sure you want to leave?</h2><p><span>Stay</span><span>Leave</span></p></div>",document.body);box.id='leave';
  leaving={box:box,pick:0};paintLeave()}
function paintLeave(){var b=leaving.box.getElementsByTagName('span');b[0].className=leaving.pick?'':'focus';b[1].className=leaving.pick?'focus':''}
function leaveKey(k){if(k===37||k===39){leaving.pick=k===39?1:0;paintLeave();return}
  if(k!==13&&k!==10009&&k!==27)return;var go=k===13&&leaving.pick===1;leaving.box.remove();leaving=null;
  if(go)try{tizen.application.getCurrentApplication().exit()}catch(e){}}

/* ---- pictures load only when they are about to be seen ---- */
var seen=window.IntersectionObserver?new IntersectionObserver(function(list){list.forEach(function(x){if(x.isIntersecting){x.target.style.backgroundImage='url("'+x.target.getAttribute('data-src')+'")';seen.unobserve(x.target)}})},{rootMargin:'400px'}):null;
function lazy(e,src){e.setAttribute('data-src',src);if(seen)seen.observe(e);else e.style.backgroundImage='url("'+src+'")'}
function row(items,cls){if(!items.length)return;var box=el('div','row '+(cls||''));grid.push(items.map(function(i){var e=el('div',i.cls||'',i.html,box);if(i.pic)lazy(i.cls==='card'?e.firstChild:e,i.pic);if(i.film)e._film=i.film;return{el:e,go:i.go}}))}
function cards(list){return list.map(function(f){return{cls:'card',film:f,html:'<div class="pic">'+(seen_[f.id]?'<i class="tick">✓</i>':'')+'</div><span>'+esc(f.t)+'</span>',pic:f.p,go:function(){open_(function(){detail(f)})}}})}
function head(name,note,go){row([{html:esc(name)+'<small>'+esc(note)+'  ›</small>',go:go}],'head')}
function titled(name,list,go){if(!list.length&&!go)return;head(name,'See all '+list.length,go||function(){open_(function(){allPage(name,list)})});
  if(list.length){grid[grid.length-1].skip=true;row(cards(list.slice(0,40)));grid[grid.length-1].titled=true}}
function allPage(name,list){el('h1','',esc(name)+'  ('+list.length+')');gridRows(list)}

/* ---- screens ---- */
var TABS=[['Home',home],['A–Z',az],['Genres',genres],['Series',series],['Channels',channels],['My Lists',myLists],['Search',search],['Surprise me',surprise],['Looks',looksPage]];
function surprise(s){s.pick=s.pick||films[Math.floor(Math.random()*films.length)];detail(s.pick)}
function tab(fn){if(fn===home){stack=[stack[0]];draw()}else if(stack.length===1)open_(fn);else{stack=[stack[0],{fn:fn}];draw()}}
function nav(s){row(TABS.map(function(t){return{cls:s.fn===t[1]?'on':'',html:t[0],go:function(){tab(t[1])}}}),'nav')}
function by(fn){return films.slice().sort(fn)}
function newest(){var now=new Date(),from=new Date(now-365*864e5).toISOString().slice(0,10),to=now.toISOString().slice(0,10);
  return films.filter(function(f){return f.rd>=from&&f.rd<=to}).sort(function(a,b){return b.rd.localeCompare(a.rd)})}
function shuffled(list,seed){return list.map(function(f){seed=(seed*9301+49297)%233280;return[seed,f]}).sort(function(a,b){return a[0]-b[0]}).map(function(x){return x[1]})}
var mix=Math.floor(Math.random()*233280);
function home(){var day=Math.floor(Date.now()/864e5);
  el('h2','','Tonight’s picks');row(shuffled(unseen(films).filter(function(f){return f.r>=7}),mix).slice(0,12).map(function(f){return{cls:'big',film:f,
    html:'<div class="shade"><h3>'+esc(f.t)+'</h3><small>'+esc([f.y,f.r?'★ '+f.r:''].filter(Boolean).join('  •  '))+'</small></div>',pic:'https://i.ytimg.com/vi/'+f.id+'/hqdefault.jpg',go:function(){open_(function(){detail(f)})}}}));
  titled('Still to Watch',stillToWatch(),function(){open_(stwPage)});
  lists.forEach(function(l){var list=listFilms(l);if(list.length)titled(l.name,list,function(){open_(function(){listPage(l)})})});
  titled('New releases',newest());
  titled('Under 100 minutes',shuffled(unseen(films).filter(function(f){return f.mn>=40&&f.mn<100}),(day+7)%233280));
  titled('Recently added',by(function(a,b){return b.d.localeCompare(a.d)||b.a-a.a}));
  titled('Best rated',by(function(a,b){return b.r-a.r}));
  GENRES.forEach(function(g){titled(g[0],shuffled(inGenre(g),(day+g[1])%233280),function(){open_(function(){genrePage(g)})})});
 
  [1970,1980,1990,2000,2010,2020].forEach(function(d){titled(d+'s',by(function(a,b){return b.r-a.r}).filter(function(f){return+f.y>=d&&+f.y<d+10}))})}
function letter(f){var x=f.sort.charAt(0).toUpperCase();return/[A-Z]/.test(x)?x:'#'}
function gridRows(list){for(var i=0;i<list.length;i+=8){row(cards(list.slice(i,i+8)));grid[grid.length-1].tiles=true}}

/* ---- genres, A–Z ---- */
function inGenre(g){return films.filter(function(f){return f.g.indexOf(g[1])>=0})}
function genres(){GENRES.forEach(function(g){var list=inGenre(g);if(list.length)titled(g[0],list,function(){open_(function(){genrePage(g)})})})}
function genrePage(g){var list=inGenre(g),letters=[],first={};el('h1','',esc(g[0])+'  ('+list.length+')');
  list.forEach(function(f,i){var l=letter(f);if(first[l]==null){first[l]=i;letters.push(l)}});
  var base=grid.length+1;row(letters.map(function(l){return{html:l,go:function(){r=base+Math.floor(first[l]/8);c=first[l]%8;focus()}}}),'letters');
  gridRows(list)}

/* ---- Still to Watch (from YouTube) and your own lists ---- */
var byId=null;
function film(id,title){if(!byId){byId={};films.forEach(function(f){byId[f.id]=f})}
  return byId[id]||(title?{id:id,t:title,sort:key_(title),y:'',r:0,g:[],k:[],o:'',mn:0,rd:'',d:'',a:0,cert:'',set:0,p:'https://i.ytimg.com/vi/'+id+'/hqdefault.jpg'}:null)}
function stillToWatch(){return stw.map(function(x){return film(x[0],x[1])}).filter(Boolean)}
function listFilms(l){return l.ids.map(function(id){return film(id)}).filter(Boolean)}
function saveLists(){store('lists',lists)}
function redraw(){var s=stack[stack.length-1],at=r,col=c,mem=grid.map(function(x){return x.pos});draw();mem.forEach(function(v,i){if(grid[i])grid[i].pos=v});r=at;c=col;focus()}
function ask(title,value,done){document.body.classList.remove('spot');view.innerHTML='<h1>'+esc(title)+'</h1>';grid=[];guide=null;var i=el('input');i.value=value||'';i.focus();
  typing=function(ok){typing=null;var v=i.value.trim();i.blur();done(ok&&v?v:null)}}
function newList(then){ask('Name your new list','',function(n){if(n){var l=lists.filter(function(x){return x.name.toLowerCase()===n.toLowerCase()})[0];
    if(!l){l={name:n,ids:[]};lists.push(l)}if(then)then(l);saveLists()}draw()})}
function chooseList(f){el('h1','','Add “'+esc(f.t)+'” to…');
  lists.forEach(function(l){var has=l.ids.indexOf(f.id)>=0;
    row([{html:(has?'✓ ':'+ ')+esc(l.name),go:function(){if(has)l.ids.splice(l.ids.indexOf(f.id),1);else l.ids.unshift(f.id);saveLists();redraw()}}],'btns')});
  row([{html:'New list…',go:function(){newList(function(l){if(l.ids.indexOf(f.id)<0)l.ids.unshift(f.id)})}}],'btns');
  el('div','meta','Press Back when you’re done.')}
function myLists(){row([{html:'New list…',go:function(){newList()}}],'btns');
  var w=stillToWatch();if(w.length)titled('Still to Watch',w,function(){open_(stwPage)});else el('div','meta','Still to Watch will appear after the next daily update.');
  lists.forEach(function(l){titled(l.name,listFilms(l),function(){open_(function(){listPage(l)})})})}
function stwPage(){var w=stillToWatch();el('h1','','Still to Watch  ('+w.length+')');el('div','meta','In the same order as your YouTube playlist.');gridRows(w)}
function listPage(l){var list=listFilms(l).sort(function(a,b){return a.sort.localeCompare(b.sort,'en',{numeric:true})});el('h1','',esc(l.name)+'  ('+list.length+')');
  row([{html:'Rename',go:function(){ask('Rename list',l.name,function(n){if(n){l.name=n;saveLists()}draw()})}},
    {html:'Delete list',go:function(){var s=stack[stack.length-1];if(!s.sure){s.sure=true;say('Press Delete list again to delete it.');return}lists.splice(lists.indexOf(l),1);saveLists();back()}}],'btns');
  if(!list.length)el('div','meta','Open any film and choose “Add to list”.');gridRows(list)}
function az(s){s.letter=s.letter||'A';
  var all='#ABCDEFGHIJKLMNOPQRSTUVWXYZ'.split('');
  row(all.map(function(l){return{html:l,go:function(){s.letter=l;s.mem=null;draw();r=1;c=all.indexOf(l);focus()}}}),'letters');
  var list=films.filter(function(f){return letter(f)===s.letter});el('h2','',s.letter+'  ('+list.length+')');gridRows(list)}
function search(s){el('h1','','Search your films');
  row([{html:s.q?'Search: '+esc(s.q):'Type a title or subject',go:function(){
    view.innerHTML='<h1>Search your films</h1>';var i=el('input');i.value=s.q||'';i.focus();
    typing=function(ok){typing=null;i.blur();if(ok){s.q=i.value.trim();s.mem=null}draw()}}}],'btns');
  if(!s.q)return;var q=s.q.toLowerCase(),list=films.filter(function(f){return[f.t].concat(f.k).join('|').toLowerCase().indexOf(q)>=0});
  el('h2','',list.length?list.length+' found':'Nothing found');gridRows(list.slice(0,160))}
function like(f){return films.filter(function(x){return x!==f}).map(function(x){var n=0;
    x.g.forEach(function(g){if(f.g.indexOf(g)>=0)n+=2});x.k.forEach(function(k){if(f.k.indexOf(k)>=0)n+=3});if(f.set&&x.set===f.set)n+=20;return[n,x]}).filter(function(a){return a[0]>3}).sort(function(a,b){return b[0]-a[0]||b[1].r-a[1].r}).slice(0,30).map(function(a){return a[1]})}

/* ---- live channels: the same idea as Free TV, worked out from the clock ---- */
var EPG='https://github.com/tomsgag-crypto/Wrestling-tv/releases/download/us-epg/us-epg.json';
var PAGES='https://tomsgag-crypto.github.io/Wrestling-tv/';
var MOVIE_CH=[['All My Movies',null],['Action',[28]],['Comedy',[35]],['Horror',[27]],['Sci-Fi',[878]],['Thriller',[53,9648]],['Crime',[80]],
  ['Drama',[18]],['Family & Animation',[10751,16]],['Fantasy & Adventure',[14,12]],['War & Western',[10752,37]],['Christmas','christmas'],['Latest Releases','new'],
  ['80s Movies',null,1980],['80s Action',[28],1980],['80s Horror',[27],1980],['80s Sci-Fi',[878],1980],
  ['90s Movies',null,1990],['90s Action',[28],1990],['90s Horror',[27],1990],['90s Sci-Fi',[878],1990],['Kids','kids']];
var GROUPS=[['Movie channels',''],['Wrestling','w'],['Football','f']],ytch=store('ytch'),ytAt=0,guide=null,made={};
function loadYt(){if(Date.now()-ytAt<72e5)return;ytAt=Date.now();
  var x=new XMLHttpRequest();x.open('GET',EPG+'?t='+Math.floor(Date.now()/3600000));x.timeout=60000;
  x.onload=function(){try{var j=JSON.parse(x.responseText).ytch;if(!j||!Object.keys(j).length)return;ytch=j;store('ytch',j);made={};if(guide){redraw()}}catch(e){}};
  x.onerror=x.ontimeout=function(){ytAt=0;if(guide&&!ytch)say('Couldn’t load the YouTube channels.')};x.send()}
function shuffle(list,seed){return list.map(function(f){seed=(seed*9301+49297)%233280;return[seed,f]}).sort(function(a,b){return a[0]-b[0]}).map(function(x){return x[1]})}
function loop(list,gap,mk){var now=Date.now()/1000,from=now-6*3600,to=now+2*86400,E0=1767225600,len=list.reduce(function(a,f){return a+f.mn*60+gap},0),ev=[];
  var t=E0+Math.floor((from-E0)/len)*len,i=0;while(t+list[i].mn*60+gap<from){t+=list[i].mn*60+gap;i=(i+1)%list.length}
  while(t<to){var f=list[i],e=t+f.mn*60+gap;ev.push(mk(f,t,e));t=e;i=(i+1)%list.length}return ev}
/* highlights channels: newest first, starting again from the top each day */
function fresh(list,mk){var now=Date.now()/1000,d=new Date();d.setHours(0,0,0,0);var day=d.getTime()/1000-86400,ev=[];
  for(;day<now+2*86400;day+=86400)for(var t=day,i=0;t<day+86400;i=(i+1)%list.length){var f=list[i],e=Math.min(t+f.mn*60,day+86400);if(e>now-6*3600)ev.push(mk(f,t,e));t=e}
  return ev}
function isXmas(f){return/\b(christmas|xmas)\b/i.test(f.t)||f.k.some(function(k){return/^(christmas|christmas (eve|party|horror|carol|present|spirit|movie|magic|special|comedy|romance)|santa claus|killer santa claus|santa|xmas)$/i.test(k)})}
function movieChannels(){var base=unseen(films).sort(function(a,b){return a.id<b.id?-1:1});
  return MOVIE_CH.map(function(ch,ci){var list=base.filter(function(f){
      if(ch[2]&&!(+f.y>=ch[2]&&+f.y<ch[2]+10))return false;if(!ch[1])return true;
      if(ch[1]==='new')return+f.y>=new Date().getFullYear()-2;if(ch[1]==='christmas')return isXmas(f);
      if(ch[1]==='kids')return/^(GB:(U|PG)|US:(G|PG))$/.test(f.cert)&&(f.g.indexOf(10751)>=0||f.g.indexOf(16)>=0)&&f.g.indexOf(27)<0;
      return ch[1].some(function(g){return f.g.indexOf(g)>=0})});
    if(list.length<3)return null;
    return{name:ch[0],ev:loop(shuffle(list,7+ci*131).map(function(f){return{f:f,mn:f.mn||100}}),120,function(x,s,e){var f=x.f;
      return{s:s,e:e,t:f.t,sub:[f.y,f.r?'★ '+f.r:''].filter(Boolean).join(' · '),desc:f.o,img:f.p,yt:f.id}})}}).filter(Boolean)}
function ytChannels(grp){return Object.keys(ytch||{}).map(function(k,ci){var v=ytch[k];if((v.g==='f'?'f':'w')!==grp)return null;
    var list=(v.v||[]).map(function(x){return{yt:x[0],t:x[1],mn:Math.max(1,x[2])}});if(list.length<5)return null;
    function mk(f,s,e){return{s:s,e:e,t:f.t.replace(/\s*\|\s*(WWE|AEW|TNA|NJPW|ROH)\b.*$/i,''),sub:v.n+' · YouTube',desc:f.t,img:'https://i.ytimg.com/vi/'+f.yt+'/mqdefault.jpg',yt:f.yt}}
    return{name:v.n.replace(/ \(YouTube\)$/,''),embed:true,ev:v.f?fresh(list,mk):loop(shuffle(list,11+ci*97),0,mk)}}).filter(Boolean)}
function groupList(g){if(!made[g]||Date.now()-made[g].at>36e5)made[g]={at:Date.now(),list:g?ytChannels(g):movieChannels()};return made[g].list}
/* the YouTube app is signed in, so Premium means no adverts; the built-in player is not */
function inApp(){return store('inapp')===true}
function channels(s){loadYt();s.grp=s.grp||'';
  row(GROUPS.map(function(g){return{cls:g[1]===s.grp?'on':'',html:g[0],go:function(){if(s.grp!==g[1]){s.grp=g[1];s.ch=0;s.top=0;s.mem=null;draw();r=1;c=GROUPS.indexOf(g);focus()}}}}).concat(s.grp?[{html:inApp()?'Plays in: My Purchases':'Plays in: YouTube app (Premium)',
    go:function(){store('inapp',!inApp());redraw()}}]:[]),'btns');
  var list=groupList(s.grp);if(!list.length){el('div','center','Loading channels…');return}
  s.ch=Math.min(s.ch||0,list.length-1);s.top=s.top||0;if(!s.t||s.t<Date.now()/1000)s.t=Date.now()/1000;
  guide={s:s,list:list,on:false,box:el('div','guide','')};paint()}
function at(ch,t){var ev=ch.ev;for(var i=0;i<ev.length;i++)if(ev[i].e>t)return i;return ev.length-1}
function clock(t){var d=new Date(t*1000);return('0'+d.getHours()).slice(-2)+':'+('0'+d.getMinutes()).slice(-2)}
function paint(){var s=guide.s,list=guide.list,now=Date.now()/1000,SPAN=9000,PX=1500/SPAN;
  if(s.t<now)s.t=now;if(s.ch<s.top)s.top=s.ch;if(s.ch>=s.top+6)s.top=s.ch-5;
  var sel=list[s.ch].ev[at(list[s.ch],s.t)],from=Math.floor(now/1800)*1800;if(s.t>=from+SPAN-600)from=Math.floor(Math.max(sel.s,now)/1800)*1800;
  var h='<div class="info"><img src="'+esc(sel.img)+'"><div><h3>'+esc(sel.t)+'</h3><small>'+esc(clock(sel.s)+' – '+clock(sel.e)+'  •  '+sel.sub)+'</small><p>'+esc(sel.desc)+'</p></div></div><div class="times">';
  for(var t=from;t<from+SPAN;t+=1800)h+='<span style="left:'+(300+(t-from)*PX)+'px">'+clock(t)+'</span>';h+='</div>';
  list.slice(s.top,s.top+6).forEach(function(ch,n){h+='<div class="line"><b>'+esc(ch.name)+'</b>';
    ch.ev.forEach(function(e){if(e.e<=from||e.s>=from+SPAN||e.e<=now)return;var a=Math.max(e.s,from),b=Math.min(e.e,from+SPAN);
      h+='<div class="prog'+(guide.on&&e===sel?' focus':'')+(e.s<=now?' now':'')+'" style="left:'+(300+(a-from)*PX)+'px;width:'+Math.max(4,(b-a)*PX-4)+'px">'+((b-a)*PX>50?esc(e.t):'')+'</div>'});
    h+='</div>'});
  h+='<div class="now-line" style="left:'+(300+(now-from)*PX)+'px;height:'+(Math.min(6,list.length-s.top)*84+10)+'px"></div>';
  guide.box.innerHTML=h}
function enterGuide(){guide.on=true;if(lit){lit.classList.remove('focus');lit=null}paint()}
function guideKey(k){var s=guide.s,ch=guide.list[s.ch],i=at(ch,s.t),now=Date.now()/1000;
  if(k===38){if(s.ch===0){guide.on=false;paint();r=1;c=grid[1].pos||0;focus();return}s.ch--}
  else if(k===40){if(s.ch<guide.list.length-1)s.ch++}
  else if(k===39){if(ch.ev[i+1])s.t=ch.ev[i+1].s+1}
  else if(k===37){s.t=i>0&&ch.ev[i-1].e>now?Math.max(now,ch.ev[i-1].s+1):now}
  else if(k===13){tune(s.ch,ch.ev[i]);return}
  else return;paint()}
setInterval(function(){if(guide&&!player&&!document.hidden)paint()},30000);
/* films open in the TV's YouTube app; free YouTube channels play here, so Back returns to the guide */
var player=null;
function tune(n,ev){var ch=guide.list[n],now=Date.now()/1000;
  if(ev.s>now+60){say(ev.t+' starts at '+clock(ev.s)+' on '+ch.name);return}
  var off=Math.max(0,Math.floor(now-ev.s-30));if(off<90)off=0;
  if(ch.embed&&!inApp()){play({id:ev.yt,t:ev.t},off);queueNext(ch,ev,off?ev.e*1000+2e4:Date.now()+(ev.e-ev.s+20)*1000,1);return}
  if(!ch.embed){play({id:ev.yt,t:ev.t},off);queueNext(ch,ev,off?ev.e*1000:Date.now()+(ev.e-ev.s-30)*1000,1);return}
  var ids=ch.ev.slice(ch.ev.indexOf(ev),ch.ev.indexOf(ev)+30).map(function(x){return x.yt}).filter(function(v,i,a){return a.indexOf(v)===i});
  closePlayer();var f=el('iframe','','',document.body);f.id='player';f.setAttribute('allow','autoplay; encrypted-media');f.tabIndex=-1;
  f.src=PAGES+'channel.html?v='+ev.yt+'&start='+off+'&list='+ids.join(',');player={f:f,n:n,ev:ev};window.focus();
  say(ch.name+' – '+ev.t+'.  Up/Down: change channel.  Right: open in YouTube app.  Back: guide.')}
/* when a channel film should have finished, open the next one (three in a row at most).
   Opening My Purchases again, or closing YouTube, cancels it. */
var nextTimer=null;
function queueNext(ch,ev,due,count){clearTimeout(nextTimer);var nx=ch.ev[ch.ev.indexOf(ev)+1];if(!nx||count>3)return;
  nextTimer=setTimeout(function(){if(!document.hidden||Date.now()-due>9e4)return;
    function go(){play({id:nx.yt,t:nx.t},0);queueNext(ch,nx,Math.max(nx.e*1000,Date.now()+(nx.e-nx.s+(ch.embed?20:-30))*1000),count+1)}
    try{tizen.application.getAppsContext(function(list){if(list.some(function(a){return/youtube|111299001912/i.test(a.appId)||a.appId===ytId}))go()},go)}catch(e){go()}},Math.max(3e4,due-Date.now()))}
function closePlayer(){if(player){player.f.remove();player=null;toast.style.display='none';window.focus()}}
function playerKey(k){if(k===10009||k===27||k===413){closePlayer();return}
  if(player.trailer&&k!==13&&k!==10252&&k!==415&&k!==19)return;
  if(k===13||k===10252||k===415||k===19){player.f.contentWindow.postMessage('toggle','*');return}
  if(k===39){var ev=player.ev;closePlayer();play({id:ev.yt,t:ev.t},0);return}
  if(k===38||k===40||k===427||k===428){var n=(player.n+((k===38||k===427)?-1:1)+guide.list.length)%guide.list.length,ch=guide.list[n];
    guide.s.ch=n;guide.s.t=Date.now()/1000;paint();tune(n,ch.ev[at(ch,Date.now()/1000)])}}

/* ---- playing in the TV's YouTube app: several ways, because TVs differ ---- */
var WAYS=[function(v){return['view','https://www.youtube.com/watch?v='+v,null]},
  function(v){return['default',null,JSON.stringify({values:'v='+v})]},
  function(v){return['view',null,'v='+v]},
  function(v){return['view',null,JSON.stringify({values:'v='+v})]}];
function way(){return(store('way')||1)%WAYS.length}
function play(f,from){var w=WAYS[way()](f.id+(from?'&t='+from+'s':'')),ids=[ytId,'9Ur5IzDKqV.TizenYouTube','111299001912'].filter(Boolean),i=0;
  say('Opening '+f.t+' in YouTube'+(from?' ('+Math.round(from/60)+' mins in)':'')+'…');
  (function next(){if(i>=ids.length){say('The TV wouldn’t open YouTube.');return}var id=ids[i++];
    try{var data=w[2]?[new tizen.ApplicationControlData('PAYLOAD',[w[2]])]:[];
      tizen.application.launchAppControl(new tizen.ApplicationControl('http://tizen.org/appcontrol/operation/'+w[0],w[1],null,null,data),id,function(){},next)}catch(e){next()}})()}
function detail(f){stack[stack.length-1].nospot=true;var bg=el('div','backdrop');bg.style.backgroundImage='url("https://i.ytimg.com/vi/'+f.id+'/hqdefault.jpg")';
  el('h1','',esc(f.t));el('div','meta',esc([f.y,f.mn?Math.floor(f.mn/60)+'h '+(f.mn%60)+'m':'',f.r?'★ '+f.r:'',f.cert.replace(/^..:/,''),GENRES.filter(function(g){return f.g.indexOf(g[1])>=0}).map(function(g){return g[0]}).join(', ')].filter(Boolean).join('  •  ')));
  el('p','about',esc(f.o));
  row([{html:'▶ Play',go:function(){play(f)}},{html:'▶ Trailer',go:function(){trailerFor(f)}},{html:seen_[f.id]?'✓ Watched':'Mark as watched',go:function(){if(seen_[f.id])delete seen_[f.id];else seen_[f.id]=1;store('seen',seen_);made={};redraw()}},{html:'+ Add to list',go:function(){open_(function(){chooseList(f)})}}],'btns');
  var same=setFilms(f.set);if(same.length>1)titled(f.setName.replace(/ Collection$/i,""),same);
  titled('More like this',like(f).filter(function(x){return!f.set||x.set!==f.set}))}

/* ---- watched films ---- */
var seen_=store('seen')||{};
function hideSeen(){return store('hideSeen')===true}
function unseen(list){return hideSeen()?list.filter(function(f){return!seen_[f.id]}):list.slice()}

/* ---- film series ---- */
function setFilms(id){return id?films.filter(function(f){return f.set===id}).sort(function(a,b){return(a.rd||a.y).localeCompare(b.rd||b.y)}):[]}
function series(){var by_={};films.forEach(function(f){if(f.set)(by_[f.set]=by_[f.set]||[]).push(f)});
  var list=Object.keys(by_).filter(function(k){return by_[k].length>1}).map(function(k){return{name:by_[k][0].setName.replace(/ Collection$/i,''),films:setFilms(+k)}})
    .sort(function(a,b){return key_(a.name).localeCompare(key_(b.name))});
  el('h1','','Film series  ('+list.length+')');list.forEach(function(x){titled(x.name,x.films)})}

/* ---- trailers, looked up by title and year ---- */
function trailerFor(f){say('Finding the trailer…');var C='https://v3-cinemeta.strem.io/',page=stack[stack.length-1];
  function plain_(t){return String(t).toLowerCase().replace(/&/g,'and').replace(/[^a-z0-9]/g,'')}
  fetch(C+'catalog/movie/top/search='+encodeURIComponent(f.t)+'.json').then(function(x){return x.json()}).then(function(j){
    var m=(j.metas||[]).filter(function(m){return plain_(m.name)===plain_(f.t)&&(!f.y||Math.abs(parseInt(m.releaseInfo,10)-f.y)<=1)})[0];
    if(!m)throw 0;return fetch(C+'meta/movie/'+m.id+'.json').then(function(x){return x.json()})}).then(function(j){
    var m=j.meta||{},a=m.trailerStreams&&m.trailerStreams[0],b=m.trailers&&m.trailers[0],v=(a&&a.ytId)||(b&&b.source);if(!v)throw 0;
    if(stack[stack.length-1]!==page||player)return;
    var e=el('iframe','','',document.body);e.id='player';e.setAttribute('allow','autoplay; encrypted-media');e.tabIndex=-1;e.src=PAGES+'trailer.html?v='+encodeURIComponent(v);
    player={f:e,trailer:true};window.focus();say('Trailer – Back to close')}).catch(function(){say('No trailer found for '+f.t)})}

/* ---- the Looks page ---- */
function spotOf(f){return{key:f.id,title:f.t,sub:[f.y,f.mn?Math.floor(f.mn/60)+'h '+(f.mn%60)+'m':'',f.r?'★ '+f.r:''].filter(Boolean).join('   •   '),text:f.o,pic:f.p}}
function looksPage(){el('h1','','Choose a look');
  for(var i=0;i<LOOKS.length;i+=4){row(LOOKS.slice(i,i+4).map(function(x){return{cls:'lk',html:lookTile(x),go:function(){setLook(x[0]);redraw()}}}),'looks')}
  row([{html:'Hide watched films from Tonight’s picks and channels: '+(hideSeen()?'On':'Off'),go:function(){store('hideSeen',!hideSeen());made={};redraw()}}],'btns')}
document.body.classList.add('app-p');
/* ---- looks: completely different designs to choose from ---- */
var LOOKS=[['classic','Classic','The one you have now','#1c1b1a','#f5f3ef','#f2b63c','sans-serif'],
  ['cinema','Cinema','A huge picture that follows what you highlight','#000','#fff','#777','Bebas Neue'],
  ['video','Video Shop','VHS boxes on wooden shelves','#10206b','#ffd400','#8a5424','Righteous'],
  ['neon','Neon','Eighties sunset and glowing edges','linear-gradient(#12032b,#a3176f)','#fff','#ff2bd6','Orbitron'],
  ['teletext','Teletext','Ceefax, with posters','#000','#ffff00','#0000c8','VT323'],
  ['magazine','Magazine','Cream pages and serif headlines','#f3ede2','#191512','#c2261f','Playfair Display'],
  ['wall','Poster Wall','Nothing but big posters','#08080a','#eee','#27d3a2','sans-serif']];
var HERO={cinema:1,magazine:1};
function look(){try{return JSON.parse(localStorage.getItem('look'))||'classic'}catch(e){return'classic'}}
function applyLook(){var b=document.body,v=look();LOOKS.forEach(function(x){b.classList.remove('look-'+x[0])});b.classList.remove('themed','spot');
  b.classList.add('look-'+v);if(v!=='classic')b.classList.add('themed')}
function setLook(v){try{localStorage.setItem('look',JSON.stringify(v))}catch(e){}applyLook()}
function lookTile(x){return'<div style="position:absolute;left:0;top:0;right:0;bottom:0;padding:22px;background:'+x[3]+';color:'+x[4]+'"><b style="font-family:\''+x[6]+'\'">'+x[1]+(x[0]===look()?' ✓':'')+'</b><small>'+x[2]+'</small><i style="background:'+x[5]+'"></i><i style="background:'+x[4]+';opacity:.35"></i><i style="background:'+x[5]+';opacity:.6"></i></div>'}
var spot=document.createElement('div');spot.id='spot';document.body.appendChild(spot);var spotKey=null;
function showSpot(f){if(!f||spotKey===f.key)return;spotKey=f.key;
  spot.innerHTML='<div class="art"></div><div class="fade"></div>'+(f.wide?'':'<img src="'+esc(f.pic)+'">')+'<div class="words"><h1>'+esc(f.title)+'</h1><small>'+esc(f.sub||'')+'</small><p>'+esc(f.text||'')+'</p></div>';
  var a=spot.firstChild;a.style.backgroundImage='url("'+String(f.wide||f.pic).replace(/["\\\n]/g,'')+'")';if(!f.wide){a.style.filter='blur(14px) brightness(.55)'}}
applyLook();

function start(){stack=[];open_(home)}

document.addEventListener('keydown',function(e){var k=e.keyCode;
  if(typing){if(k===13||k===65376){e.preventDefault();typing(true)}else if(k===10009||k===65385){e.preventDefault();typing(false)}return}
  if(player){e.preventDefault();playerKey(k);return}
  if(leaving){e.preventDefault();leaveKey(k);return}
  if(k===10009||k===27){e.preventDefault();back();return}
  if(guide&&guide.on){e.preventDefault();guideKey(k);return}
  if(!grid.length)return;
  if(k===37&&c===0&&grid[r].titled){grid[r].pos=0;r--;focus()}
  else if(grid[r].skip&&(k===37||k===39)){r++;c=grid[r].pos||0;focus()}
  else if(k===37){c--;focus()}else if(k===39){c++;focus()}else if(k===38){move(-1)}else if(k===40){move(1)}else if(k===13){grid[r][c].go()}else return;e.preventDefault()});
/* a fresh set of Tonight's picks when you come back to the app */
var away=0;document.addEventListener('visibilitychange',function(){if(document.hidden){away=Date.now();if(player)closePlayer()}
  else{clearTimeout(nextTimer);if(away&&Date.now()-away>60000){mix=Math.floor(Math.random()*233280);if(!typing&&stack.length===1)redraw()}}});
try{tizen.application.getAppsInfo(function(list){list.forEach(function(a){if(/^youtube$/i.test(a.name))ytId=a.id})},function(){})}catch(e){}
load();

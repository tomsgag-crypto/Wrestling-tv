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
/* ---- his own groupings on top of the film collections ----
   JOIN puts several collections together in place of the separate ones; UNIVERSES adds a folder and keeps them.
   Each is [name, collection numbers, extra titles that belong to no collection]. */
var JOIN=[
  ['Alien',[8091,135416,1434946],[]],
  ['The Lord of the Rings and The Hobbit',[119,121938],['The Lord of the Rings: The War of the Rohirrim']],
  ['Evil Dead',[1960,1826734],[]],
  ['Halloween',[91361,126209],[]],
  ['Mortal Kombat',[9818,931431],[]],
  ['Pet Sematary',[10789,830781],[]],
  ['Star Wars',[10],['Rogue One: A Star Wars Story','Solo: A Star Wars Story','Star Wars: The Clone Wars','The Mandalorian and Grogu']],
  ['The Lion King',[94032,762512],[]],
  ['The Strangers',[487765,1172926],[]],
  ['The Texas Chainsaw Massacre',[111751,425175],[]]];
var UNIVERSES=[
  ['Marvel Cinematic Universe',[131292,131296,131295,86311,284433,422834,618529,529892,623911,531241],
    ['The Incredible Hulk','Black Widow','Shang-Chi and the Legend of the Ten Rings','Eternals','Deadpool & Wolverine','Thunderbolts*','The Fantastic 4: First Steps']],
  ['DC Extended Universe',[209131,531242,468552,573693,724848],
    ['Justice League (2017)','Zack Snyder\'s Justice League','Birds of Prey (and the Fantabulous Emancipation of One Harley Quinn)','Black Adam','The Flash (2023)','Blue Beetle']],
  ['DC Animated',[421904,876125,256287,334996,290933,466894,386162,1313822],
    ['Batman and Harley Quinn','Batman vs Teenage Mutant Ninja Turtles','Batman: Assault on Arkham','Batman: Gotham Knight','Batman: Gotham by Gaslight','Batman: The Dark Knight Returns','Batman: The Killing Joke','Constantine: City of Demons - The Movie','Green Lantern: Emerald Knights','Suicide Squad: Hell to Pay','Superman/Shazam!: The Return of Black Adam','Superman: Doomsday','The Death and Return of Superman']],
  ['Batman',[120794,263,948485],[]],
  ['Spider-Man, all of them',[556,125574,531241,573436],[]],
  ['X-Men Universe',[748,453993,448150],['The New Mutants']],
  ['Wizarding World',[1241,435259],[]],
  ['The Conjuring Universe',[313086,402074,968052,1533646],[]],
  ['Monsterverse',[1767969,535313,1539140],[]]];
/* a title followed by (year) only matches that year */
function inGroup(f,g){if(f.col&&g[1].indexOf(f.col)>=0)return true;
  return g[2].some(function(t){var y=/ \((\d{4})\)$/.exec(t);if(y)t=t.slice(0,y.index);return key_(t)===f.sort&&(!y||String(f.y)===y[1])})}
function join(){films.forEach(function(f){f.col=f.set;JOIN.forEach(function(g){if(inGroup(f,g)){f.set=g[1][0];f.setName=g[0]}})})}
function build(m){var had={};films=Object.keys(m).map(function(id){var x=m[id];if(!x.t||x.dup||x.x||(x.tm&&had[x.tm]))return null;if(x.tm)had[x.tm]=1;
    return{id:id,t:x.t,sort:key_(x.t),y:x.y||'',r:x.r||0,g:x.g||[],k:x.k||[],o:x.o||'',mn:x.mn||0,vc:x.vc||0,rd:x.rd||'',d:x.d||'',a:x.a||0,cert:x.cr||'',set:x.c?x.c[0]:0,setName:x.c?x.c[1]:'',
      p:x.p?'https://image.tmdb.org/t/p/w342'+x.p:'https://i.ytimg.com/vi/'+id+'/hqdefault.jpg'}}).filter(Boolean);
  join();films.sort(function(a,b){return a.sort.localeCompare(b.sort,'en',{numeric:true})})}
function load(){view.innerHTML='<div class="center">Loading your films…</div>';
  var x=new XMLHttpRequest();x.open('GET',META+'?t='+Math.floor(Date.now()/3600000));x.timeout=40000;
  function fail(){var old=store('films');if(old){films=old;start()}else view.innerHTML='<div class="center">Couldn’t load your films.<br>Check the internet connection and open the app again.</div>'}
  x.onload=function(){try{var j=JSON.parse(x.responseText);build(j.m);if(j.stw){stw=j.stw;store('stw',stw)}}catch(e){return fail()}if(!films.length)return fail();store('films',films);start()};
  x.onerror=x.ontimeout=fail;x.send()}

/* ---- moving around: every row remembers where you were ---- */
function focus(){focus_();paintStage()}
function focus_(){if(lit){lit.classList.remove('focus');lit=null}
  if(!grid.length)return;r=Math.max(0,Math.min(r,grid.length-1));c=Math.max(0,Math.min(c,grid[r].length-1));var e=grid[r][c].el,box=e.parentNode;lit=e;e.classList.add('focus');if(e._film)showSpot(spotOf(e._film));
  var left=e.offsetLeft-box.offsetLeft;if(left<box.scrollLeft+4)box.scrollLeft=Math.max(0,left-4);if(left+e.offsetWidth>box.scrollLeft+box.clientWidth)box.scrollLeft=left+e.offsetWidth-box.clientWidth+14;
  view.scrollTop=0;var page=document.body.getBoundingClientRect(),bottom=(e.getBoundingClientRect().bottom-page.top)*1920/page.width;if(box.className.indexOf('head')>=0){if(bottom>600)view.scrollTop=bottom-600}else if(bottom>1050)view.scrollTop=bottom-1010+(e.offsetHeight>300?0:40)}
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
function row(items,cls){if(!items.length)return;var box=el('div','row '+(cls||''));grid.push(items.map(function(i){var e=el('div',i.cls||'',i.html,box);if(i.pic)lazy(/^card/.test(i.cls)?e.firstChild:e,i.pic);if(i.film)e._film=i.film;return{el:e,go:i.go}}))}
function cards(list){return list.map(function(f){return{cls:'card',film:f,html:'<div class="pic">'+(seen_[f.id]?'<i class="tick">✓</i>':'')+bar(f)+'</div><span>'+esc(f.t)+'</span>',pic:f.p,go:function(){open_(function(){detail(f)})}}})}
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
function home(){var day=Math.floor(Date.now()/864e5);settle(opened);
  titled('Continue watching',contFilms());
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
function gridRows(list){var n=STAGE[look()]?Math.max(1,list.length):8;for(var i=0;i<list.length;i+=n){row(cards(list.slice(i,i+n)));grid[grid.length-1].tiles=true}}

/* ---- genres, A–Z ---- */
function inGenre(g){return films.filter(function(f){return f.g.indexOf(g[1])>=0})}
function genres(){GENRES.forEach(function(g){var list=inGenre(g);if(list.length)titled(g[0],list,function(){open_(function(){genrePage(g)})})})}
var SORTS_=[['A–Z'],['Most popular',function(a,b){return b.vc-a.vc}],['Top rated',function(a,b){return(b.vc>=50)-(a.vc>=50)||b.r-a.r}],
  ['Newest',function(a,b){return(b.rd||b.y).localeCompare(a.rd||a.y)}],['Oldest',function(a,b){return(a.rd||a.y||'9').localeCompare(b.rd||b.y||'9')}],
  ['Shortest',function(a,b){return(a.mn||999)-(b.mn||999)}],['Longest',function(a,b){return b.mn-a.mn}],['Recently bought',function(a,b){return b.d.localeCompare(a.d)||b.a-a.a}]];
function genrePage(g){var list=inGenre(g),by_=Math.max(0,Math.min(SORTS_.length-1,store('gsort')||0));el('h1','',esc(g[0])+'  ('+list.length+')');
  row(SORTS_.map(function(x,i){return{cls:i===by_?'on':'',html:x[0],go:function(){store('gsort',i);redraw()}}}),'btns sorts');
  if(by_){gridRows(list.sort(SORTS_[by_][1]));return}
  var letters=[],first={};list.forEach(function(f,i){var l=letter(f);if(first[l]==null){first[l]=i;letters.push(l)}});
  var base=grid.length+1,n=STAGE[look()]?list.length:8;row(letters.map(function(l){return{html:l,go:function(){r=base+Math.floor(first[l]/n);c=first[l]%n;focus()}}}),'letters');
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
  if(k===13||k===10252||k===415||k===19){player.f.paused=!player.f.paused;player.f.contentWindow.postMessage('toggle','*');return}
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
  row([{html:watching(f.id)?'▶ Continue':'▶ Play',go:function(){startWatch(f);play(f)}},{html:'▶ Trailer',go:function(){trailerFor(f)}},{html:seen_[f.id]?'✓ Watched':'Mark as watched',go:function(){if(seen_[f.id])delete seen_[f.id];else{seen_[f.id]=1;forget(f.id)}store('seen',seen_);made={};redraw()}},{html:'+ Add to list',go:function(){open_(function(){chooseList(f)})}}].concat(watching(f.id)?[{html:'Remove from Continue watching',go:function(){forget(f.id);redraw()}}]:[]),'btns');
  var same=setFilms(f.set);if(same.length>1)titled(f.setName.replace(/ Collection$/i,""),same);
  titled('More like this',like(f).filter(function(x){return!f.set||x.set!==f.set}))}

/* ---- continue watching ----
   YouTube plays the film, so the app can't read where you got to. It remembers what you pressed Play on
   and estimates from how long you were away. */
var cont=store('cont')||[],opened=Date.now();
function watching(id){return cont.filter(function(x){return x.id===id})[0]}
function forget(id){cont=cont.filter(function(x){return x.id!==id});store('cont',cont)}
function startWatch(f){var old=watching(f.id);forget(f.id);cont.unshift({id:f.id,t:f.t,mins:old?old.mins:0,at:Date.now()});cont=cont.slice(0,20);store('cont',cont)}
function settle(before){var now=Date.now();
  cont=cont.filter(function(x){if(!x.at||x.at>=before)return true;
    var gone=(now-x.at)/6e4,f=film(x.id,x.t),run=(f&&f.mn)||120;delete x.at;
    if(gone<4)return x.mins>0; /* backed straight out */
    if(gone>run+30)return true; /* came back much later: keep it, we can't tell how far you got */
    x.mins+=gone;return x.mins<run*.9});
  store('cont',cont)}
function contFilms(){return cont.map(function(x){return film(x.id,x.t)}).filter(Boolean)}
function bar(f){var x=watching(f.id);return x&&x.mins?'<b class="cw"><b style="width:'+Math.min(100,Math.round(x.mins/(f.mn||120)*100))+'%"></b></b>':''}

/* ---- watched films ---- */
var seen_=store('seen')||{};
function hideSeen(){return store('hideSeen')===true}
function unseen(list){return hideSeen()?list.filter(function(f){return!seen_[f.id]}):list.slice()}

/* ---- film series ---- */
function setFilms(id){return id?films.filter(function(f){return f.set===id}).sort(function(a,b){return(a.rd||a.y).localeCompare(b.rd||b.y)}):[]}
function series(){var by_={};films.forEach(function(f){if(f.set)(by_[f.set]=by_[f.set]||[]).push(f)});
  var list=Object.keys(by_).filter(function(k){return by_[k].length>1}).map(function(k){return{id:'set'+k,name:by_[k][0].setName.replace(/ Collection$/i,''),films:setFilms(+k)}})
    .concat(UNIVERSES.map(function(g){return{id:'u'+g[1][0]+g[0],name:g[0],films:films.filter(function(f){return inGroup(f,g)}).sort(function(a,b){return(a.rd||String(a.y)).localeCompare(b.rd||String(b.y))})}})
      .filter(function(x){return x.films.length>1}))
    .sort(function(a,b){var big=function(x){return x.id[0]==='u'||/^set(8091|119|10)$/.test(x.id)};return big(b)-big(a)||key_(a.name).localeCompare(key_(b.name))});
  el('h1','','Film series  ('+list.length+')');
  var tiles=list.map(function(x){var f=x.films[0],n=x.films.length+' films',face={id:x.id,t:x.name,y:f.y,r:0,mn:0,o:n,p:f.p,sub:n};
    return{cls:'card set',film:face,html:'<div class="pic"></div><span>'+esc(x.name)+'</span><small>'+n+'</small>',pic:f.p,go:function(){open_(function(){el('h1','',esc(x.name)+'  ('+x.films.length+')');gridRows(x.films)})}}});
  var per=STAGE[look()]?Math.max(1,tiles.length):8;for(var i=0;i<tiles.length;i+=per){row(tiles.slice(i,i+per));grid[grid.length-1].tiles=true}}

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
function looksPage(){el('h1','','Choose a look');el('div','hint meta','Version 29 Dec 18:00');
  for(var i=0;i<LOOKS.length;i+=4){row(LOOKS.slice(i,i+4).map(function(x){return{cls:'lk',html:lookTile(x),go:function(){setLook(x[0]);redraw()}}}),'looks')}
  row([{html:'Hide watched films from Tonight’s picks and channels: '+(hideSeen()?'On':'Off'),go:function(){store('hideSeen',!hideSeen());made={};redraw()}}],'btns')}
document.body.classList.add('app-p');
/* ---- looks: completely different designs to choose from ---- */
var LOOKS=[['classic','Classic','The one you started with','#1c1b1a','#f5f3ef','#f2b63c','sans-serif'],
  ['video','Video Shop','Tape spines; yours turns round','#10206b','#ffd400','#8a5424','Righteous'],
  ['telly','Old Telly','A wooden TV, scanlines and all','#3d4a3f','#39ff5a','#8a5a30','VT323'],
  ['tv90','90s TV','A silver nineties set on a glass stand','#23252f','#7db4ff','#111218','VT323'],
  ['bed80','80s Bedroom','Wood panelling, posters and a lava lamp','#5a341c','#ffb347','#2a170b','VT323'],
  ['fire','Fireside','A stone fireplace with a real flickering fire','linear-gradient(120deg,#123528,#6b2410)','#ffb050','#10231c','VT323'],
  ['space','Space Room','A starship lounge with planets outside the windows','linear-gradient(120deg,#060a24,#23357a)','#6fb8ff','#0a0f2c','VT323'],
  ['horror','Horror Den','Halloween: orange lights, carved pumpkins and candles','linear-gradient(120deg,#160a08,#5a1f10)','#ff8a2a','#170d0b','VT323'],
  ['den','School Den','Sunset blinds, a boombox and a lava lamp','linear-gradient(120deg,#8a3a22,#d98a4a)','#ffb45c','#3a1d16','VT323'],
  ['penthouse','Top Floor','A neon city of the future, with flying cars','linear-gradient(120deg,#1a0b45,#b0307a)','#4fe6ff','#14102e','VT323'],
  ['city','Rainy City','A wet neon night through the window','linear-gradient(120deg,#081028,#4a1030)','#ff4f7a','#0b0f1a','VT323'],
  ['neon','Neon Bedroom','Neon signs and fairy lights','linear-gradient(120deg,#5b1247,#123a6b)','#ff4fa3','#140d26','VT323'],
  ['board','Departures','An airport flip board','#0b0b0c','#ffc51a','#ffc51a','VT323'],
  ['cinema','Cinema','A huge picture that follows you','#000','#fff','#777','Bebas Neue'],
  ['wall','Poster Wall','Nothing but big posters','#08080a','#eee','#27d3a2','sans-serif'],
  ['magazine','Magazine','Cream pages and serif headlines','#f3ede2','#191512','#c2261f','Playfair Display']];
var HERO={cinema:1,magazine:1};
function look(){var v;try{v=JSON.parse(localStorage.getItem('look'))}catch(e){}return LOOKS.some(function(x){return x[0]===v})?v:'classic'}
function applyLook(){var b=document.body,v=look();LOOKS.forEach(function(x){b.classList.remove('look-'+x[0])});b.classList.remove('themed','spot');
  b.classList.add('look-'+v);if(v!=='classic')b.classList.add('themed')}
function setLook(v){try{localStorage.setItem('look',JSON.stringify(v))}catch(e){}applyLook()}
function lookTile(x){return'<div style="position:absolute;left:0;top:0;right:0;bottom:0;padding:22px;background:'+x[3]+';color:'+x[4]+'"><b style="font-family:\''+x[6]+'\'">'+x[1]+(x[0]===look()?' ✓':'')+'</b><small>'+x[2]+'</small><i style="background:'+x[5]+'"></i><i style="background:'+x[4]+';opacity:.35"></i><i style="background:'+x[5]+';opacity:.6"></i></div>'}
var spot=document.createElement('div');spot.id='spot';document.body.appendChild(spot);var spotKey=null;
function showSpot(f){if(!f||spotKey===f.key)return;spotKey=f.key;
  spot.innerHTML='<div class="art"></div><div class="fade"></div>'+(f.wide?'':'<img src="'+esc(f.pic)+'">')+'<div class="words"><h1>'+esc(f.title)+'</h1><small>'+esc(f.sub||'')+'</small><p>'+esc(f.text||'')+'</p></div>';
  var a=spot.firstChild;a.style.backgroundImage='url("'+String(f.wide||f.pic).replace(/["\\\n]/g,'')+'")';if(!f.wide){a.style.filter='blur(14px) brightness(.55)'}}

/* scene looks: draw the row you're on as a crate, a telly, a board and so on */
var STAGE={crate:1,table:1,board:1,wheel:1}, VERT={board:1,wheel:1}, stageOn=false, stageRow=null, stageEls={};
var stage=document.createElement('div');stage.id='stage';document.body.appendChild(stage);
function mini(f){return f.t!==undefined?{title:f.t,pic:f.p,wide:/^[\w-]{11}$/.test(f.id)?'https://i.ytimg.com/vi/'+f.id+'/hqdefault.jpg':f.p,year:f.y,rating:f.r,sub:f.sub||[f.y,f.mn?Math.floor(f.mn/60)+'h '+(f.mn%60)+'m':'',f.r?'★ '+f.r:''].filter(Boolean).join('   •   ')}
  :{title:f.name,pic:f.poster,wide:/^tt/.test(f._id)?'https://images.metahub.space/background/medium/'+f._id+'/img':f.poster,year:f.year||'',rating:'',sub:[f.note,f.year].filter(Boolean).join('   •   ')}}
function css_(u){return'url("'+String(u||'').replace(/["\\\n]/g,'')+'")'}
function catName(row){var p=row[0].el.parentNode.previousElementSibling,n='';
  if(p)n=p.classList.contains('head')?p.firstElementChild.firstChild.textContent:/^H[12]$/.test(p.tagName)?p.textContent:'';
  if(!n){var h=view.querySelector('h1');n=h?h.textContent:''}return n}
function place(v,i,d){var side=d<0?-1:1,far=Math.abs(d);
  if(v==='crate')return d<0?'translateY(420px)':d?'translateY('+(-d*30)+'px) scale('+(1-d*.04)+')':'translate(810px,-130px) rotate(4deg) scale(1.08)';
  if(v==='table'){var n=i%10,x=130+(n%5)*345+((i*53)%50-25),y=185+Math.floor(n/5)*440+((i*31)%40-20),a=(i*47)%17-8;
    return'translate('+x+'px,'+y+'px) '+(d?'rotate('+a+'deg)':'rotate(0deg) scale(1.22)')}
  if(v==='board')return'';
  if(v==='wheel')return'translate('+Math.round(-far*far*2)+'px,'+d*96+'px) rotate('+d*3.2+'deg)'+(d?'':' scale(1.08)');
  return''}
function isCards(x){return!!(x&&x[0]&&x[0].el._film)}
function isMenu(x){return!!(x&&x[0]&&x[0].el.parentNode.classList.contains('nav'))}
var menubar=document.createElement('div');menubar.id='menubar';document.body.appendChild(menubar);
function paintMenu(){var menu=isMenu(grid[0])&&view.querySelector('.nav')?grid[0]:null;
  menubar.style.display=menu?'flex':'none';if(!menu)return;
  menubar.innerHTML=menu.map(function(m,i){return'<span class="'+(m.el.classList.contains('on')?'on ':'')+(r===0&&i===c?'focus':'')+'">'+m.el.innerHTML+'</span>'}).join('')}
new MutationObserver(function(){if(!view.querySelector('.nav'))menubar.style.display='none'}).observe(view,{childList:true});
function paintStage(){paintMenu();var v=look(),menu=isMenu(grid[0])?grid[0]:null,onMenu=!!(menu&&r===0),row=grid[r],at=c;
  if(TVS[v])vcrBrowse(onMenu,row,at);
  if(onMenu){row=grid.filter(isCards)[0];at=row?Math.min(row.pos||0,row.length-1):0}
  var cell=isCards(row)&&row[at];stageOn=!!(STAGE[v]&&cell);stage.style.display=stageOn?'block':'none';if(!stageOn)return;
  if(row.more)row.more(at+14);
  if(stageRow!==row||stage.className!==v){stageRow=row;stageEls={};stage.className=v;
    stage.innerHTML='<div class="art"></div>'+'<div class="well"></div>'+(v==='crate'?'<div class="box"></div>':'')+(v==='wheel'?'<div class="big"></div>':'')+
      '<div class="cat">'+esc(catName(row))+'</div><div class="help">'+(VERT[v]?'▲ ▼ films    ◀ ▶ change list':'◀ ▶ films    ▲ ▼ change list')+'</div><div class="say"><b></b><small></small></div>'}
  var well=stage.querySelector('.well'),from=at,to=at;
  if(v==='crate'){from=at-1;to=at+7}else if(v==='table'){from=at-at%10;to=from+9}else if(v==='board'){from=Math.max(0,Math.min(at-5,row.length-11));to=from+10}else if(v==='wheel'){from=at-4;to=at+4}
  from=Math.max(0,from);to=Math.min(row.length-1,to);
  Object.keys(stageEls).forEach(function(k){if(k<from||k>to){stageEls[k].remove();delete stageEls[k]}});
  for(var i=from;i<=to;i++){var f=row[i].el._film;if(!f)continue;var m=mini(f),d=i-at,e=stageEls[i];
    if(!e){e=stageEls[i]=document.createElement('div');e.className='it';
      if(v==='board')e.innerHTML='<span>'+esc(m.title)+'</span><em>'+esc([m.year,m.rating?'★'+m.rating:''].filter(Boolean).join('  '))+'</em>';
      else if(v==='wheel')e.textContent=m.title;
      else{e.style.backgroundImage=css_(m.pic);if(v==='table')e.innerHTML='<span>'+esc(m.title)+'</span>'}
      well.appendChild(e)}
    e.classList.toggle('on',!d);
    if(v==='board')e.style.top=(180+(i-from)*78)+'px';else e.style.transform=place(v,i,d);
    e.style.zIndex=v==='crate'&&!d?250:100-Math.abs(d);
    if(v==='crate')e.style.opacity=d<0?0:1}
  var now=mini(cell.el._film);stage.querySelector('.help').textContent=onMenu?'◀ ▶ menu    ▼ into the films':(VERT[v]?'▲ ▼ films    ◀ ▶ change list    BACK menu':'◀ ▶ films    ▲ ▼ change list    BACK menu');stage.querySelector('.say b').textContent=now.title;stage.querySelector('.say small').textContent=now.sub;
  if(v==='board')stage.querySelector('.art').style.backgroundImage=css_(now.pic);
  if(v==='wheel'){stage.querySelector('.art').style.backgroundImage=css_(now.pic);stage.querySelector('.big').style.backgroundImage=css_(now.pic)}}
/* in the list-shaped looks, up and down walk the films and left and right change list */
/* each TV: its picture, where the screen is, and where the recorder's display is */
var TVS={telly:{img:'crt',x:112,y:44,w:1472,h:828,r:44,v:[1116,944,396,96]},tv90:{img:'tv90',x:288,y:60,w:1344,h:756,r:30,v:[1210,964,330,80]},
  bed80:{img:'bed80',x:480,y:220,w:960,h:540,r:26,v:[972,884,330,80]},fire:{img:'fire',x:190,y:170,w:1040,h:585,r:26,v:[738,876,330,80],fire:[1505,672,290,246]},space:{img:'space',x:540,y:360,w:840,h:472,r:26,v:[950,912,330,80]},horror:{img:'horror',x:690,y:170,w:1040,h:585,r:26,v:[1238,876,330,80]},den:{img:'den',x:190,y:170,w:1040,h:585,r:26,v:[738,876,330,80]},city:{img:'city',x:850,y:230,w:880,h:495,r:26,v:[1312,846,330,80],panes:[[40,40,354,254],[406,40,354,254],[40,306,354,594],[406,306,354,594]]},penthouse:{img:'penthouse',x:530,y:400,w:860,h:484,r:18,v:[795,932,330,80],sky:[[262,94,168,752],[452,94,1016,288],[1490,94,170,752],[452,382,58,464],[1410,382,58,464]],rain:[[262,94,168,752],[452,94,1016,288],[1490,94,170,752],[452,382,58,464],[1410,382,58,464]]},neon:{img:'neon',x:480,y:220,w:960,h:540,r:26,v:[972,884,330,80]}};
var dressed='';
function tvPicture(t){return PAGES+t.img+'.webp?v=19'}
function dressTv(){var id=look(),t=TVS[id];if(!t||dressed===id)return;dressed=id;var s=document.documentElement.style;
  s.setProperty('--tx',t.x+'px');s.setProperty('--ty',t.y+'px');s.setProperty('--tw',t.w+'px');s.setProperty('--th',t.h+'px');s.setProperty('--tr',t.r+'px');s.setProperty('--ts',String(t.w/1920));
  crt.style.backgroundImage='url('+tvPicture(t)+')';
  var fl=crt.querySelector('.flash');fl.style.opacity=0;fl.style.display=t.panes?'block':'none';fl.style.backgroundImage=t.panes?'url('+PAGES+t.img+'_flash.webp?v=19)':'';
  var rn=crt.querySelector('.rain');var wet=t.panes||t.rain;rn.style.display=wet?'block':'none';rn.className='rain'+(t.rain?' fine':'');hangRain(rn,wet);hangCars(crt.querySelector('.sky'),t.sky);var v=crt.querySelector('.vfd').style;v.left=t.v[0]+'px';v.top=t.v[1]+'px';v.width=t.v[2]+'px';v.height=t.v[3]+'px';
  var f=crt.querySelector('.fire').style;f.display=t.fire?'block':'none';if(t.fire){f.left=t.fire[0]+'px';f.top=t.fire[1]+'px';f.width=t.fire[2]+'px';f.height=t.fire[3]+'px'}}
/* flames for the fireplace: heat rises up a small grid and cools as it goes, drawn stretched over the hearth */
var FW=58,FH=50,heat=new Uint8Array(FW*FH),fireImg=null,HUE=[];
for(var h_=0;h_<37;h_++){var q=h_/36;HUE.push([Math.min(255,q*640),Math.max(0,Math.min(235,q*q*330-20)),Math.max(0,q*q*q*190-60),Math.min(235,Math.max(0,q*430-40))])}
function burn(){var t=TVS[look()],b=document.body;if(!t||!t.fire||document.hidden||!(b.classList.contains('tv')||b.classList.contains('crt')))return;
  var g=crt.querySelector('.fire').getContext('2d'),x,y,i;if(!fireImg)fireImg=g.createImageData(FW,FH);
  for(x=0;x<FW;x++){var mid=1-Math.pow(Math.abs(x-FW/2)/(FW/2),3);heat[(FH-1)*FW+x]=Math.max(0,Math.round(36*mid-(Math.random()<.3?14:0)))}
  for(y=1;y<FH;y++)for(x=0;x<FW;x++){i=y*FW+x;var d=(Math.random()*3)|0,to=i-FW+d-1,v=heat[i]-(Math.random()<.62?1:0)-(Math.random()<.16?2:0);heat[to<0?i-FW:to]=v>0?v:0}
  for(i=0;i<FW*FH;i++){var c=HUE[heat[i]];fireImg.data[i*4]=c[0];fireImg.data[i*4+1]=c[1];fireImg.data[i*4+2]=c[2];fireImg.data[i*4+3]=c[3]}
  g.putImageData(fireImg,0,0)}
setInterval(burn,70);
/* rainy city: rain falling past the window, and now and then lightning that lights the whole room.
   The drops are drawn once and then slid down the glass by the graphics chip, so it stays smooth while a film plays */
var strikeAt=0,flashes=[];
function rainSheet(n,len,alpha){var cv=document.createElement('canvas');cv.width=240;cv.height=1500;var g=cv.getContext('2d');g.lineCap='round';g.lineWidth=2;
  for(var i=0;i<n;i++){var x=Math.random()*240,y=Math.random()*1500,l=len*(.6+Math.random()),a=alpha*(.5+Math.random());g.strokeStyle='rgba(190,210,255,'+a+')';
    [-240,0,240].forEach(function(dx){[-1500,0,1500].forEach(function(dy){g.beginPath();g.moveTo(x+dx,y+dy);g.lineTo(x+dx-l*.16,y+dy+l);g.stroke()})})}
  return cv.toDataURL()}
var sheets=null;
function hangRain(box,panes){box.innerHTML='';if(!panes)return;sheets=sheets||[rainSheet(55,34,.34),rainSheet(70,20,.22)];
  panes.forEach(function(p){var w=el('div','pane','',box),s=w.style;s.left=p[0]+'px';s.top=p[1]+'px';s.width=p[2]+'px';s.height=p[3]+'px';
    sheets.forEach(function(u,n){var d=el('i','fall'+n,'',w);d.style.backgroundImage='url('+u+')';d.style.height=(p[3]+1500)+'px';d.style.width=(p[2]+240)+'px'})})}
/* top floor: flying cars crossing the windows, drawn once and slid across by the graphics chip */
/* height, size, seconds to cross, head start, heading */
/* traffic a long way off: tiny lights streaming across the top of the window, one way on each level */
function farLane(seed,dir){var c=document.createElement('canvas');c.width=1200;c.height=16;var g=c.getContext('2d'),x=10,n=seed;
  function rnd(){n=(n*9301+49297)%233280;return n/233280}
  while(x<1170){var y=5+rnd()*5,w=4+rnd()*3,head=dir>0?x+w:x,tail=dir>0?x-13:x+w+13,t=g.createLinearGradient(head,0,tail,0),col=dir>0?'205,232,255':'255,128,96';
    t.addColorStop(0,'rgba('+col+',.75)');t.addColorStop(1,'rgba('+col+',0)');g.fillStyle=t;g.fillRect(Math.min(head,tail),y,Math.abs(head-tail),1.5);
    g.fillStyle='rgba('+col+',.28)';g.fillRect(head-3,y-1.5,6,4.5);g.fillStyle='#fff';g.fillRect(head-1,y,2,1.5);x+=26+rnd()*46}
  return c.toDataURL()}
function hangCars(box,sky){box.innerHTML='';if(!sky){box.style.display='none';return}box.style.display='block';
  box.style.clipPath="path('"+sky.map(function(r){return'M'+r[0]+' '+r[1]+'h'+r[2]+'v'+r[3]+'h-'+r[2]+'z'}).join('')+"')";
  [[116,1,75,.9,7],[142,-1,58,1,31],[172,1,96,.55,83]].forEach(function(l){var d=el('div','lane','',box),s=d.style;
    s.top=l[0]+'px';s.opacity=l[3];s.backgroundImage='url('+farLane(l[4],l[1])+')';s.animationName=l[1]>0?'farr':'farl';s.animationDuration=l[2]+'s'})}
function weather(){var t=TVS[look()],b=document.body;if(!t||!t.panes||document.hidden||!(b.classList.contains('tv')||b.classList.contains('crt'))){strikeAt=0;return}
  var now=Date.now();if(!strikeAt)strikeAt=now+2500;if(now>strikeAt){strikeAt=now+7000+Math.random()*13000;strike()}}
function strike(){var f=crt.querySelector('.flash');flashes.forEach(clearTimeout);
  flashes=[[0,.85,0],[90,.1,0],[190,1,0],[330,.55,.12],[470,0,.9]].map(function(s){return setTimeout(function(){f.style.transition=s[2]?'opacity '+s[2]+'s ease-out':'none';f.style.opacity=s[1]},s[0])})}
setInterval(weather,500);
var crt=document.createElement('div');crt.id='crt';crt.innerHTML='<div class="flash"></div><div class="rain"></div><div class="sky"></div><canvas class="fire" width="58" height="50"></canvas><div class="vfd"></div>';document.documentElement.appendChild(crt);
new MutationObserver(function(){var b=document.body,on=!!TVS[look()]&&(b.classList.contains('playing')||!!document.querySelector('iframe#player,iframe#trailer'));
  dressTv();var tv=!!TVS[look()]&&!on;if(b.classList.contains('tv')!==tv)b.classList.toggle('tv',tv);
  if(b.classList.contains('crt')!==on){b.classList.toggle('crt',on);vcrTick()}}).observe(document.body,{childList:true,attributes:true,attributeFilter:['class']});
/* the video recorder's display: seven-segment digits */
var SEG={0:'abcdef',1:'bc',2:'abged',3:'abgcd',4:'fgbc',5:'afgcd',6:'afgedc',7:'abc',8:'abcdefg',9:'abcdfg',C:'afed',H:'fegbc',' ':''};
var BARS={a:'5,0 29,0 24,7 10,7',b:'34,4 34,28 30,32 27,28 27,10',c:'34,34 34,58 27,52 27,34 30,31',d:'10,55 24,55 29,62 5,62',e:'0,34 4,31 7,34 7,52 0,58',f:'0,4 7,10 7,28 4,31 0,28',g:'6,31 10,28 24,28 28,31 24,35 10,35'};
function vfd(digits,left,right){var w=0,out='';
  digits.split('').forEach(function(ch){
    if(ch===':'){out+='<g transform="translate('+w+',0)" fill="#7dffdc"><rect x="3" y="17" width="7" height="8"/><rect x="1" y="39" width="7" height="8"/></g>';w+=20;return}
    out+='<g transform="translate('+w+',0)">'+'abcdefg'.split('').map(function(s){return'<polygon points="'+BARS[s]+'" fill="'+((SEG[ch]||'').indexOf(s)>=0?'#7dffdc':'rgba(125,255,220,.07)')+'"/>'}).join('')+'</g>';w+=44});
  return'<svg viewBox="0 0 396 96"><g transform="translate('+((396-w+10)/2+4)+',9) skewX(-5)">'+out+'</g><g fill="#7dffdc" font-family="sans-serif" font-size="17" font-weight="bold"><text x="14" y="89">'+left+'</text><text x="382" y="89" text-anchor="end">'+right+'</text></g></svg>'}
function vcrNow(){
  if(document.body.classList.contains('playing')){try{var av=webapis.avplay;return{s:av.getCurrentTime()/1000,p:av.getState()==='PAUSED'}}catch(e){return{s:0}}}
  var f=document.querySelector('iframe#player,iframe#trailer');if(!f)return null;
  if(f.sec===undefined){var m=f.src.match(/[?&]start=(\d+)/);f.sec=m?+m[1]:0;f.at=Date.now()}
  if(!f.paused)f.sec+=(Date.now()-f.at)/1000;f.at=Date.now();return{s:f.sec,p:f.paused}}
var vcrLast='';
function vcrTick(){if(!document.body.classList.contains('crt'))return;var v=vcrNow();if(!v)return;
  var s=Math.max(0,Math.floor(v.s||0)),two=function(n){return(n<10?'0':'')+n},m=Math.floor(s/60);
  var h=vfd(Math.floor(s/3600)+':'+two(m%60)+':'+two(s%60),v.p?'❚❚ PAUSE':'▶ PLAY',m+(m===1?' MINUTE':' MINUTES'));
  vcrShow(h)}
function vcrShow(h){if(h!==vcrLast)crt.querySelector('.vfd').innerHTML=vcrLast=h}
/* while browsing, the recorder shows where you are in the list */
function vcrBrowse(onMenu,row,at){if(document.body.classList.contains('crt'))return;var n=onMenu||!row?0:at+1;
  vcrShow(vfd('CH '+(n<10?'0':'')+n,'■ STOP',n&&isCards(row)?n+' OF '+row.length:'MENU'))}
setInterval(vcrTick,500);
if(TVS[look()])(new Image()).src=tvPicture(TVS[look()]);
function turn(k){return stageOn&&VERT[look()]&&isCards(grid[r])?({38:37,40:39,37:38,39:40}[k]||k):k}
applyLook();

function start(){stack=[];open_(home)}

document.addEventListener('keydown',function(e){var k=turn(e.keyCode);
  if(typing){if(k===13||k===65376){e.preventDefault();typing(true)}else if(k===10009||k===65385){e.preventDefault();typing(false)}return}
  if(player){e.preventDefault();playerKey(k);return}
  if(leaving){e.preventDefault();leaveKey(k);return}
  if(k===10009||k===27){e.preventDefault();back();return}
  if(guide&&guide.on){e.preventDefault();guideKey(k);return}
  if(!grid.length)return;
  if(k===37&&c===0&&grid[r].titled&&!stageOn){grid[r].pos=0;r--;focus()}
  else if(grid[r].skip&&(k===37||k===39)){r++;c=grid[r].pos||0;focus()}
  else if(k===37){c--;focus()}else if(k===39){c++;focus()}else if(k===38){move(-1)}else if(k===40){move(1)}else if(k===13){grid[r][c].go()}else return;e.preventDefault()});
/* a fresh set of Tonight's picks when you come back to the app */
var away=0;document.addEventListener('visibilitychange',function(){if(document.hidden){away=Date.now();if(player)closePlayer()}
  else{clearTimeout(nextTimer);if(away){settle(Infinity);if(!typing&&stack.length===1&&!player)redraw()}if(away&&Date.now()-away>60000){mix=Math.floor(Math.random()*233280);if(!typing&&stack.length===1)redraw()}}});
try{tizen.application.getAppsInfo(function(list){list.forEach(function(a){if(/^youtube$/i.test(a.name))ytId=a.id})},function(){})}catch(e){}
load();

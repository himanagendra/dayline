'use strict';

const app = document.querySelector('#app');
const nav = document.querySelector('#nav');
const scrollArea = document.querySelector('#scroll');
const paths = {
  settings:'M9.5 4 10 2h4l.6 2.2 2 .9 2.1-.7 2 3.4-1.6 1.6.2 2.4 1.7 1.5-1.9 3.5-2.3-.4-1.9 1.3-.5 2.3h-4l-.7-2.2-2-.9-2.1.6-2-3.4L5 13.5l-.1-2.4-1.7-1.5 2-3.5 2.2.4z M15 11.5a3 3 0 1 0-6 0 3 3 0 0 0 6 0z',
  mark:'M3 13v3m4-7v9m5-13v14m5-12v10m4-8v4', calendar:'M4 7h16v13H4z M4 10h16 M8 4v5m8-5v5',
  people:'M16 20v-2a5 5 0 0 0-10 0v2 M11 11a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7z M17 5a3 3 0 0 1 0 6m1 3a5 5 0 0 1 3 5',
  right:'m9 5 7 7-7 7',left:'m15 5-7 7 7 7',down:'m6 9 6 6 6-6',clock:'M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18z M12 7v5l3 2',
  incoming:'M19 5 5 19m0-9v9h9',outgoing:'M5 19 19 5m-9 0h9v9',missed:'m3 6 7 8 9-9m-6 0h6v6',phone:'M7 3H4c-1 9 8 18 17 17v-4l-5-2-2 3c-3-1-6-4-7-7l3-2z',
  search:'M17 17l4 4 M10.5 17.5a7 7 0 1 0 0-14 7 7 0 0 0 0 14z',list:'M8 6h12M8 12h12M8 18h12M4 6h.1M4 12h.1M4 18h.1'
};
function icon(name){return '<svg class="ico" viewBox="0 0 24 24" aria-hidden="true"><path d="'+paths[name]+'"/></svg>'}
function esc(s){return String(s).replace(/[&<>"']/g, ch=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[ch]))}
const brand = '<div class="brand"><span class="mark">'+icon('mark')+'</span>Dayline</div>';
const dateKey = d=>[d.getFullYear(),String(d.getMonth()+1).padStart(2,'0'),String(d.getDate()).padStart(2,'0')].join('-');
const dateOf = key=>{const [y,m,d]=key.split('-').map(Number);return new Date(y,m-1,d,12)};
function step(d,n){const next=new Date(d);next.setDate(next.getDate()+n);return next}
function monthStart(d){return new Date(d.getFullYear(),d.getMonth(),1,12)}
function monday(d){return step(d,-((d.getDay()+6)%7))}
const fmt=(d,options)=>d.toLocaleDateString(undefined,options);
const clock=t=>new Date(t).toLocaleTimeString(undefined,{hour:'numeric',minute:'2-digit'});
const today=()=>dateKey(new Date());
const labels=['Other','Incoming','Outgoing','Missed','Voicemail','Declined','Blocked','Answered elsewhere'];
const typeLabel=n=>labels[n]||'Other';
const glyph=n=>n===2?'outgoing':n===1?'incoming':n===3||n===5||n===6?'missed':'phone';
const plural=(n,word)=>n.toLocaleString()+' '+word+(n===1?'':'s');
function duration(sec,styled=false){
  const units=[[Math.floor(sec/3600),'h'],[Math.floor(sec%3600/60),'m'],[sec%60,'s']];
  return units.filter(([n],i)=>n || (i===2&&!sec)).map(([n,u])=>styled?n.toLocaleString()+'<small>'+u+'</small>':n.toLocaleString()+u).join(styled?'':' ');
}
function talk(row){return row[3]===1||row[3]===2?row[2]:0}
let data={status:'loading'}, people=new Map(),byPerson=new Map(),byDay=new Map(), all=[];
let state={tab:'calendar',mode:'month',date:today(),sort:'time',profile:null,search:'',scope:'recent',limit:60,logs:false};
let undo=[], generation=0;
let options={};
function readOptions(){options=JSON.parse(PhoneApp.options());document.documentElement.dataset.theme=options.theme||'grove'}
let callDays=[], callMonths=[];
function availableDate(key){
  if(byDay.has(key))return key;
  for(let i=callDays.length-1;i>=0;i--)if(callDays[i]<=key)return callDays[i];
  return callDays[0]||today();
}
function adjacentDate(direction){
  const d=dateOf(state.date);
  if(state.mode==='day')return callDays[callDays.indexOf(state.date)+direction];
  const first=state.mode==='month'?monthStart(d):monday(d);
  const last=state.mode==='month'?new Date(d.getFullYear(),d.getMonth()+1,0,12):step(first,6);
  if(direction>0)return callDays.find(key=>key>dateKey(last));
  const before=dateKey(first);
  for(let i=callDays.length-1;i>=0;i--)if(callDays[i]<before)return callDays[i];
}
function index(data){
  people=new Map((data.people||[]).map(p=>[p.id,p]));byPerson=new Map();byDay=new Map();all=data.calls||[];
  for(const row of all){
    const key=dateKey(new Date(row[1]));
    if(!byDay.has(key))byDay.set(key,[]);byDay.get(key).push(row);
    if(!byPerson.has(row[0]))byPerson.set(row[0],[]);byPerson.get(row[0]).push(row);
  }
  callDays=Array.from(byDay.keys()).sort();
  callMonths=Array.from(new Set(callDays.map(key=>key.slice(0,7))));
}
async function refreshHistory(){
  const seq=++generation;
  let next; try{const r=await fetch('/history',{cache:'no-store'});next=await r.json()}catch(e){next={status:'error'}}
  if(seq!==generation)return;
  data=next;index(data);readOptions();
  if(state.profile&&!people.has(state.profile))state.profile=null;
  render();
}
function remember(){PhoneApp.saveView(JSON.stringify({state,undo}))}
function restoreView(saved){try{const v=JSON.parse(saved);Object.assign(state,v.state);undo=v.undo||[];render()}catch(e){}}
function move(changes,save=false){
  if(save){undo.push({state:Object.assign({},state),scroll:scrollArea.scrollTop});if(undo.length>20)undo.shift()}
  Object.assign(state,{limit:60,logs:false},changes);render();scrollArea.scrollTop=0;
}
function goBack(){
  if(undo.length){const prev=undo.pop();state=prev.state;render();scrollArea.scrollTop=prev.scroll;return true}
  if(state.tab!=='calendar'||state.profile){move({tab:'calendar',profile:null});return true}return false;
}

function summary(rows){
  const s={seconds:0,types:{},count:rows.length};
  for(const row of rows){s.seconds+=talk(row);s.types[row[3]]=(s.types[row[3]]||0)+1}return s;
}
function hero(rows,title,bars=[],calendarTime=false){
  const s=summary(rows),peak=Math.max(1,...bars);
  const [hours,minutes]=calendarDuration(s.seconds).split(':');
  const displayedTime=calendarTime?hours+'<small>h</small> '+minutes+'<small>m</small>':duration(s.seconds,true);
  const keys=[1,2,3,...Object.keys(s.types).map(Number).filter(n=>![1,2,3].includes(n))];
  return '<section class="hero" aria-label="'+title+'"><div class="herohead"><span class="eyebrow">'+title+'</span><div class="wave" aria-hidden="true">'+bars.map(n=>'<i style="height:'+Math.round(2+20*Math.sqrt(n/peak))+'px"></i>').join('')+'</div></div>'+
    '<div class="heroMetrics"><div class="metric"><div class="big" id="talk-time">'+displayedTime+'</div><div class="metricLabel">'+icon('clock')+'Talk time</div></div><div class="metric"><div class="big" id="call-total">'+s.count.toLocaleString()+'</div><div class="metricLabel">'+icon('phone')+'Total calls</div></div></div>'+
    '<div class="herofoot">'+keys.map(n=>'<span class="key '+(n===3?'missed':'')+'">'+icon(glyph(n))+'<b>'+(s.types[n]||0).toLocaleString()+'</b> '+typeLabel(n)+'</span>').join('')+'</div></section>';
}
function grouped(rows){
  const map=new Map();
  for(const r of rows){let g=map.get(r[0]);if(!g){g={person:people.get(r[0]),seconds:0,last:r[1],count:0};map.set(r[0],g)}g.seconds+=talk(r);g.count++}
  return [...map.values()];
}
function sortGroups(list,key){
  const name=(a,b)=>a.person.name.localeCompare(b.person.name);
  return list.sort((a,b)=>(key==='name'?name(a,b):key==='duration'?b.seconds-a.seconds:b.last-a.last)||b.last-a.last||name(a,b));
}
const tints=['#dbe8c7','#f0ddca','#d3e7df','#e4dcf0','#f0e6bc','#d7e4f1'];
function avatar(p){
  let hash=0;for(let i=0;i<p.id.length;i++)hash=(hash*31+p.id.charCodeAt(i))|0;
  const words=p.name.trim().split(/\s+/);const initials=(Array.from(words[0]||'')[0]||'')+(words.length>1?(Array.from(words[words.length-1])[0]||''):'');
  return '<span class="avatar" aria-hidden="true" style="--tint:'+tints[Math.abs(hash)%tints.length]+'">'+(p.id.startsWith('contact:')?esc(initials.toLocaleUpperCase()):icon('phone'))+'</span>';
}
function row(g,day=false){
  const p=g.person;
  return '<button class="row" data-person="'+esc(p.id)+'"><span class="nameSide">'+avatar(p)+'<span class="nameText"><span class="name">'+esc(p.name)+'</span><span class="sub">'+plural(g.count,'call')+(day?' · '+clock(g.last):'')+'</span></span></span><span class="end time">'+duration(g.seconds)+icon('right')+'</span></button>';
}
function empty(heading,detail){return '<div class="empty"><strong>'+heading+'</strong>'+detail+'</div>'}
function contactNotice(){
  if(data.archiveOnly)return '<div class="notice">Showing your saved archive.<button data-do="permissions">Reconnect live call history</button></div>';
  if(data.contactError)return '<div class="notice">Contacts could not be loaded.<button data-do="retry">Try again</button></div>';
  return data.contacts?'':'<div class="notice">Show saved contact names and combine their numbers.<button data-do="contacts">Allow contacts</button></div>';
}
function section(name,extra=''){return '<div class="section"><h2>'+name+'</h2>'+extra+'</div>'}
function more(total){return total>state.limit?'<button class="moreBlock" data-do="more">Show more ('+(total-state.limit).toLocaleString()+')</button>':''}
function logs(rows){
  return '<div class="card">'+(rows.length?rows.slice(0,state.limit).map(r=>'<div class="log"><span class="logicon '+(r[3]===3?'miss':'')+'">'+icon(glyph(r[3]))+'</span><span class="nameText"><span class="name">'+(state.profile?typeLabel(r[3]):esc(people.get(r[0]).name))+'</span><span class="sub">'+(state.profile?fmt(new Date(r[1]),{month:'short',day:'numeric',year:'numeric'}):typeLabel(r[3]))+' · '+clock(r[1])+'</span></span><span class="end time">'+duration(talk(r))+'</span></div>').join('')+more(rows.length):empty('No calls','No entries in the available call history.'))+'</div>';
}
function dayView(rows){
  const groups=sortGroups(grouped(rows),state.sort);
  return section('People on this day','<small>'+plural(groups.length,'caller')+'</small>')+
    '<div class="choices" aria-label="Sort people">'+[['time','Latest call'],['duration','Talk time'],['name','Name A–Z']].map(([id,title])=>'<button class="chip" data-sort="'+id+'" aria-pressed="'+(state.sort===id)+'">'+title+'</button>').join('')+'</div>'+
    '<div class="card">'+(rows.length?groups.slice(0,state.limit).map(g=>row(g,true)).join('')+more(groups.length):empty('No calls this day','Choose another date to see its calls.'))+'</div>'+
    (rows.length?section('Call timeline','<button class="more" data-do="logs">'+(state.logs?'Hide':'Show calls')+icon('down')+'</button>')+(state.logs?logs(rows):''):'');
}
function calendarDuration(seconds){
  const minutes=Math.floor(seconds/60);
  return Math.floor(minutes/60)+':'+String(minutes%60).padStart(2,'0');
}
function calendarCell(d,month,weekly){
  const key=dateKey(d), totals=summary(byDay.get(key)||[]);
  if(!weekly && d.getMonth()!==month)return '<span class="cell blank" aria-hidden="true"></span>';
  const weekday=weekly?'<span class="wday">'+fmt(d,{weekday:'short'})+'</span>':'';
  if(!totals.count)return '<button class="cell noCalls" disabled aria-label="'+fmt(d,{month:'long',day:'numeric'})+', no calls">'+weekday+'<span>'+d.getDate()+'</span></button>';
  const elapsed=calendarDuration(totals.seconds);
  const values=options.metric==='calls'?[totals.count]:options.metric==='hours'?[elapsed]:[totals.count,elapsed];
  const digits=values.join('').length;
  const label=fmt(d,{month:'long',day:'numeric',year:'numeric'})+', '+plural(totals.count,'call')+', '+duration(totals.seconds)+' talk time';
  return '<button class="cell has '+(key===today()?'today ':'')+(key===state.date?'selected':'')+'" data-date="'+key+'" aria-label="'+esc(label)+'">'+weekday+'<span>'+d.getDate()+'</span><span class="cellMetrics '+(values.length===1?'single':'')+'" style="--digits:'+digits+'">'+values.map(v=>'<span>'+v+'</span>').join('')+'</span></button>';
}
function metricLegend(){
  const entries=[];
  if(options.metric!=='hours')entries.push(icon('phone')+' Calls');
  if(options.metric!=='calls')entries.push(icon('clock')+' Hr:min');
  return '<span class="legend">'+entries.join(' · ')+'</span>';
}
function monthGrid(first){
  const start=monday(first);
  const length=new Date(first.getFullYear(),first.getMonth()+1,0).getDate();
  const cells=Math.ceil(((first.getDay()+6)%7+length)/7)*7;
  const weekdays=Array.from({length:7},(_,i)=>'<span>'+fmt(step(start,i),{weekday:'short'})+'</span>').join('');
  const dates=Array.from({length:cells},(_,i)=>calendarCell(step(start,i),first.getMonth(),false)).join('');
  return '<div class="card cal"><div class="weekdays">'+weekdays+'</div><div class="grid">'+dates+'</div></div>';
}
function datePicker(){
  const month=state.picker, year=month.slice(0,4), index=callMonths.indexOf(month);
  const first=dateOf(month+'-01');
  const opt=(value,label,current)=>'<option value="'+value+'"'+(value===current?' selected':'')+'>'+label+'</option>';
  const years=Array.from(new Set(callMonths.map(key=>key.slice(0,4))));
  const months=callMonths.filter(key=>key.slice(0,4)===year);
  return '<button class="back" data-do="back">'+icon('left')+'Back</button><h1>Choose a date</h1>'+
    '<div class="pickerFields"><label>Month<select id="pickMonth">'+months.map(key=>opt(key,fmt(dateOf(key+'-01'),{month:'long'}),month)).join('')+'</select></label>'+
    '<label>Year<select id="pickYear">'+years.map(key=>opt(key,key,year)).join('')+'</select></label></div>'+
    '<div class="period"><h2>'+fmt(first,{month:'long',year:'numeric'})+'</h2><div class="arrows">'+[-1,1].map(n=>
      '<button class="iconbtn" data-month-step="'+n+'" aria-label="'+(n<0?'Previous':'Next')+' month with calls" '+(callMonths[index+n]?'':'disabled')+'>'+icon(n<0?'left':'right')+'</button>').join('')+'</div></div>'+
    monthGrid(first)+'<div class="pickerNote">'+metricLegend()+'<p>Only dates with calls can be selected.</p></div>';
}
function calendar(){
  const d=dateOf(state.date), mode=state.mode, first=mode==='month'?monthStart(d):mode==='week'?monday(d):d;
  const length=mode==='month'?new Date(d.getFullYear(),d.getMonth()+1,0).getDate():mode==='week'?7:1;
  const days=Array.from({length},(_,i)=>step(first,i)), buckets=days.map(d=>byDay.get(dateKey(d))||[]);
  const rows=[].concat(...buckets);
  const title=mode==='month'?fmt(d,{month:'long',year:'numeric'}):mode==='day'?fmt(d,{weekday:'short',day:'numeric',month:'short',year:'numeric'}):fmt(first,{month:'short',day:'numeric'})+' – '+fmt(days[6],{day:'numeric',month:'short',year:'numeric'});
  const controls='<div class="period"><button class="periodTitle" data-do="date" '+(callDays.length?'':'disabled ')+'aria-label="Choose date, '+title+'">'+title+icon('down')+'</button><div class="arrows">'+[-1,1].map(n=>'<button class="iconbtn" '+(adjacentDate(n)?'':'disabled ')+'data-step="'+n+'" aria-label="'+(n<0?'Previous ':'Next ')+mode+'">'+icon(n<0?'left':'right')+'</button>').join('')+'</div></div>';
  let body='<div class="header">'+brand+'<div class="headActions"><button class="pill" data-do="history">'+icon('clock')+'All time</button><button class="pill" data-do="today" '+(callDays.length?'':'disabled')+'>'+icon('calendar')+(byDay.has(today())?'Today':'Latest call')+'</button><button class="iconbtn gear" data-do="settings" aria-label="Settings">'+icon('settings')+'</button></div></div>'+
    '<div class="segment" aria-label="Calendar view">'+['month','week','day'].map(m=>'<button data-mode="'+m+'" aria-pressed="'+(m===mode)+'">'+m[0].toUpperCase()+m.slice(1)+'</button>').join('')+'</div>'+controls+
    hero(rows,{month:'Month in review',week:'Week in review',day:'Day in review'}[mode],buckets.map(b=>summary(b).seconds),true)+contactNotice();
  if(!callDays.length)return body+section('Call calendar')+'<div class="card">'+empty('No calls yet','Dates become available when your phone or archive contains a call.')+'</div>';
  if(mode==='day')return body+dayView(rows);
  if(mode==='month'){
    body+=section('Call calendar',metricLegend())+monthGrid(first);
  }else{
    body+=section('This week',metricLegend())+'<div class="card cal week"><div class="grid">'+days.map(x=>calendarCell(x,d.getMonth(),true)).join('')+'</div></div>'+
      section('Daily totals','<small>Hr:min</small>')+'<div class="card">'+days.map((x,i)=>'<button '+(!byDay.has(dateKey(x))?'disabled ':'')+'class="row" data-date="'+dateKey(x)+'"><span class="weekDate"><strong>'+fmt(x,{weekday:'long'})+'</strong><small>'+plural(buckets[i].length,'call')+'</small></span><span class="end">'+calendarDuration(summary(buckets[i]).seconds)+icon('right')+'</span></button>').join('')+'</div>';
  }
  const top=sortGroups(grouped(rows),'duration').slice(0,3);
  return body+section('Most talk time','<small>This '+mode+'</small>')+'<div class="card">'+(top.length?top.map(g=>row(g)).join(''):empty('No calls this '+mode,'Browse another period or tap a date.'))+'</div>';
}
function personGroups(){
  const needle=state.search.trim().toLocaleLowerCase(), digits=needle.replace(/[^\d+]/g,'');
  const hits=[...people.values()].filter(p=>{
    if(state.scope==='recent'&&!byPerson.has(p.id))return false;
    if(state.scope==='saved'&&!p.id.startsWith('contact:'))return false;
    return !needle||p.name.toLocaleLowerCase().includes(needle)||(p.numbers||[]).some(n=>n.includes(needle)||(digits&&n.replace(/[^\d+]/g,'').includes(digits)));
  });
  const groups=hits.map(p=>{const calls=byPerson.get(p.id)||[];return {person:p,count:calls.length,seconds:summary(calls).seconds,last:calls.length?calls[0][1]:0}});
  return sortGroups(groups,state.scope==='recent'?'duration':'name');
}
function peopleResults(){
  const groups=personGroups();
  return section(state.scope==='recent'?'By talk time':'Saved contacts','<small>'+groups.length.toLocaleString()+' results</small>')+'<div class="card">'+(groups.length?groups.slice(0,state.limit).map(g=>row(g)).join('')+more(groups.length):empty('No matches',state.search?'Try another name or phone number.':'People will appear here when available.'))+'</div>';
}
function peopleScreen(){
  return '<div class="header">'+brand+'</div><h1>People</h1>'+contactNotice()+
    '<label class="search">'+icon('search')+'<input id="search" type="search" autocomplete="off" aria-label="Search by name or number" placeholder="Search by name or number" value="'+esc(state.search)+'"></label>'+
    '<div class="choices">'+[['recent','Call history'],['saved','Contacts']].map(([k,label])=>'<button class="chip" aria-pressed="'+(state.scope===k)+'" data-scope="'+k+'">'+label+'</button>').join('')+'</div><div id="results">'+peopleResults()+'</div>';
}
function allTime(){
  const s=summary(all), top=sortGroups(grouped(all),'duration');
  const received=[1,3,5,6,7].reduce((n,k)=>n+(s.types[k]||0),0);
  const span=all.length?fmt(new Date(all[all.length-1][1]),{day:'numeric',month:'short',year:'numeric'})+' – '+fmt(new Date(all[0][1]),{day:'numeric',month:'short',year:'numeric'}):'No call records yet';
  return '<div class="backline"><button class="back" data-do="back">'+icon('left')+'Back</button></div><h1>All time</h1><p class="range">'+span+'</p>'+hero(all,'Available history')+
    section('Received calls')+'<div class="card incomingTotal"><strong>'+received.toLocaleString()+'</strong><div><b>Calls to you</b><span class="sub">Includes answered, missed, declined, blocked and answered elsewhere.</span></div></div>'+
    section('People by talk time','<small>All time</small>')+'<div class="card">'+(top.length?top.slice(0,state.limit).map(g=>row(g)).join('')+more(top.length):empty('No call history','Calls will appear here when available.'))+'</div>';
}
function profile(){
  const p=people.get(state.profile),calls=byPerson.get(p.id)||[];
  return '<div class="backline"><button class="back" data-do="back">'+icon('left')+'Back</button></div><div class="profile">'+avatar(p)+'<h1>'+esc(p.name)+'</h1><span class="sub">'+(p.id.startsWith('contact:')?'Saved contact':p.id.startsWith('hidden:')?'Caller identity unavailable':'Unsaved number')+'</span></div>'+
    hero(calls,'All-time summary')+(calls.length?'<div class="facts"><span>First call · '+fmt(new Date(calls[calls.length-1][1]),{month:'short',day:'numeric',year:'numeric'})+'</span></div>':'')+section('Call history','<small>Latest first</small>')+logs(calls);
}
const themes=[['grove','Grove','#193e32','#dbf58a'],['mono','Black & white','#171717','#ffffff'],['black','Pure black','#000000','#a1a1a1'],['slate','Graphite grey','#343a41','#c5cbd3'],['ocean','Ocean blue','#173e62','#9bd9ef'],['plum','Plum & rose','#542d50','#ffd0df']];
function settingsScreen(){
  const minute=options.minute||0,scheduled=new Date();scheduled.setHours(Math.floor(minute/60),minute%60,0,0);
  const time=clock(scheduled.getTime());
  const themeButtons=themes.map(([key,label,a,b])=>'<button class="themeTile" data-theme="'+key+'" aria-pressed="'+(options.theme===key)+'"><i style="background:linear-gradient(120deg,'+a+' 52%,'+b+' 52%)"></i>'+label+'</button>').join('');
  const metrics=[['calls','Calls only'],['hours','Hours only'],['both','Both']];
  const backup=options.enabled?'<button class="chip" data-do="backupTime">Change time · '+time+'</button>':'';
  return '<div class="backline"><button class="back" data-do="back">'+icon('left')+'Back</button></div><h1>Settings</h1>'+
    section('Theme')+'<div class="themeGrid">'+themeButtons+'</div>'+
    section('Under each date')+'<div class="choices">'+metrics.map(([key,label])=>'<button class="chip" data-metric="'+key+'" aria-pressed="'+(options.metric===key)+'">'+label+'</button>').join('')+'</div>'+
    section('Daily backup')+'<div class="card backup"><div class="line"><b>Automatic backup</b><button class="switch" role="switch" aria-label="Automatic backup" aria-checked="'+!!options.enabled+'" data-do="'+(options.enabled?'disableBackup':'backupTime')+'"><span></span></button></div>'+
    '<p>Keep call history and contact cards on this phone. Saved calls stay in your calendar as Android removes older entries.</p>'+backup+
    (options.enabled?'<p>Next backup · '+new Date(options.due).toLocaleString()+'<br>Android may delay it to save battery.</p>':'')+
    '<div class="line backupInfo"><b>Real-time backup</b><button class="switch" role="switch" aria-label="Real-time backup" aria-checked="'+!!options.rtEnabled+'" data-do="realtime"><span></span></button></div>'+
    '<p>Save the current log and capture new or updated calls when Android writes them. Works independently of the daily contact backup.</p>'+
    (options.rtEnabled?'<p>'+(!options.rtPhone?'Call-log monitoring is on. Phone permission also enables ringing and disconnect checks.<br>':'')+
      (options.rtRing?'Last ring detected · '+new Date(options.rtRing).toLocaleString()+'<br>':'')+
      (options.rtLast?'Last call-log check · '+new Date(options.rtLast).toLocaleString():'Waiting for the first call-log check.')+'</p>':'')+
    (options.rtEnabled&&options.rtProblem?'<p role="alert">'+esc(options.rtProblem)+'</p>':'')+
    '<div class="backupInfo">'+(options.last?'<b>Last backup</b><br>'+new Date(options.last).toLocaleString()+'<br>'+plural(options.calls,'call')+' · '+plural(options.people,'contact'):options.calls?plural(options.calls,'call')+' archived · No full contact backup yet':'No backup yet')+'</div>'+
    (options.problem?'<p role="alert">'+esc(options.problem)+'</p>':'')+'<div class="choices"><button class="chip" data-do="backupNow" '+(options.writing?'disabled':'')+'>'+(options.writing?'Backing up…':'Back up now')+'</button>'+
    (options.last||options.calls?'<button class="chip" data-do="exportCopy">Export a copy</button>':'')+'</div><p class="fine">The archive is stored in Dayline. Export a copy to keep it if you uninstall the app.</p></div>'+
    section('Share Dayline')+'<div class="card backup"><p>Send someone the download link for the latest Android app.</p><button class="chip" data-do="shareApp">Share download link</button></div>';
}
function fullLog(){
  const filter=state.filter||0,rows=filter?all.filter(r=>r[3]===filter):all;
  let prev='',body='';
  for(const r of rows.slice(0,state.limit)){
    const day=dateKey(new Date(r[1]));
    if(day!==prev){
      if(prev)body+='</div>';
      body+=section(fmt(new Date(r[1]),{weekday:'short',day:'numeric',month:'short',year:'numeric'}))+'<div class="card">';
      prev=day;
    }
    const p=people.get(r[0]);
    body+='<button class="row" data-person="'+esc(p.id)+'"><span class="nameSide">'+avatar(p)+'<span class="nameText"><span class="name">'+esc(p.name)+'</span><span class="sub">'+clock(r[1])+' · '+typeLabel(r[3])+'</span></span></span><span class="end">'+duration(talk(r))+icon('right')+'</span></button>';
  }
  return '<div class="header">'+brand+'</div><h1>Call log</h1><div class="choices">'+[[0,'All'],[1,'Incoming'],[2,'Outgoing'],[3,'Missed']].map(([n,label])=>'<button class="chip" data-filter="'+n+'" aria-pressed="'+(filter===n)+'">'+label+'</button>').join('')+'</div><div class="sub">'+plural(rows.length,'call')+' · Latest first</div>'+
    (body?body+'</div>'+more(rows.length):empty('No calls','No matching calls in your history.'));
}
function render(){
  if(data.status==='loading')return;
  if(data.status!=='ok'){
    nav.innerHTML='';
    if(state.settings){app.innerHTML=settingsScreen();return}
    const perm=data.status==='permission';
    app.innerHTML='<div class="permission">'+brand+'<h1>'+(perm?'Your call calendar':'Call history unavailable')+'</h1><p>'+(perm?'Allow call history to see when you called and how long you talked. Contacts permission shows saved names and groups a person’s numbers. Everything stays on this phone.':'Android could not open your call history. Check call log access in the app permissions and try again.')+'</p><button class="primary" data-do="'+(perm?'permissions':'retry')+'">'+(perm?'Connect call history':'Try again')+'</button> <button class="iconbtn" data-do="settings" aria-label="Settings">'+icon('settings')+'</button></div>';return;
  }
  state.date=availableDate(state.date);
  if(state.picker && !callMonths.includes(state.picker))state.picker=callDays.length?state.date.slice(0,7):null;
  app.innerHTML=state.picker?datePicker():state.settings?settingsScreen():state.profile&&people.has(state.profile)?profile():state.tab==='people'?peopleScreen():state.tab==='list'?fullLog():state.overview?allTime():calendar();
  nav.innerHTML=['calendar','people','list'].map(t=>'<button class="navItem" data-tab="'+t+'" '+(state.tab===t?'aria-current="page"':'')+'><span class="navIcon">'+icon(t)+'</span>'+(t==='calendar'?'Calendar':t==='list'?'Call log':'People')+'</button>').join('');
  remember();
}
document.addEventListener('change',e=>{
  if(e.target.id!=='pickYear' && e.target.id!=='pickMonth')return;
  const id=e.target.id;
  state.picker=id==='pickYear'?callMonths.find(key=>key.slice(0,4)===e.target.value):e.target.value;
  render();document.getElementById(id).focus();
});
document.addEventListener('input',e=>{if(e.target.id==='search'){state.search=e.target.value;state.limit=60;document.querySelector('#results').innerHTML=peopleResults();remember()}});
document.addEventListener('click',e=>{
  const b=e.target.closest('button');if(!b)return;const a=b.dataset;
  if(a.tab){undo=[];move({tab:a.tab,profile:null,overview:false,settings:false,picker:null});return}
  if(a.theme||a.metric){const key=a.theme?'theme':'metric';PhoneApp.preference(key,a[key]);readOptions();render();return}
  if(a.filter!==undefined){move({filter:Number(a.filter)});return}
  if(a.person){move({profile:a.person},true);return}
  if(a.mode){move({mode:a.mode});return}
  if(a.date && byDay.has(a.date)){move({date:a.date,mode:'day',picker:null},!state.picker);return}
  if(a.monthStep){
    const month=callMonths[callMonths.indexOf(state.picker)+Number(a.monthStep)];
    if(month){state.picker=month;render()}
    return;
  }
  if(a.scope){move({scope:a.scope});return}
  if(a.sort){state.sort=a.sort;render();return}
  if(a.step){
    const key=adjacentDate(Number(a.step));
    if(key)move({date:key});
    return;
  }
  switch(a.do){
    case 'settings':move({settings:true},true);break;
    case 'realtime':PhoneApp.realtime(!options.rtEnabled);break;
    case 'backupTime':PhoneApp.backupTime();break;
    case 'disableBackup':PhoneApp.disableBackup();break;
    case 'backupNow':PhoneApp.backupNow();break;
    case 'exportCopy':PhoneApp.exportCopy();break;
    case 'shareApp':PhoneApp.shareApp();break;
    case 'history':move({overview:true},true);break;
    case 'today':if(callDays.length)move({date:byDay.has(today())?today():callDays[callDays.length-1]});break;
    case 'date':if(callDays.length)move({picker:state.date.slice(0,7)},true);break;
    case 'back':goBack();break;
    case 'more':state.limit+=60;render();break;
    case 'logs':state.logs=!state.logs;render();break;
    case 'contacts':PhoneApp.permissions(true);break;
    case 'permissions':PhoneApp.permissions(false);break;
    case 'retry':refreshHistory();break;
  }
});
refreshHistory();

// The night shift. Tiny raster artwork for the presence card and launcher.
// Rebuild with pngjs 7, from the project root.
const fs=require('fs'),{PNG}=require('pngjs')
let seed=19191, rand=()=>((seed=seed*16807%2147483647)/2147483647)
const n=(a,b)=>a+Math.floor(rand()*(b-a+1)), clip=x=>Math.min(1,Math.max(0,x))
const rgb=v=>typeof v==='string'?v.match(/../g).map(a=>parseInt(a,16)):v
const mix=(a,b,w)=>rgb(a).map((r,i)=>Math.round(r+(rgb(b)[i]-r)*clip(w)))
let W=336,H=116,buf
const start=(w,h)=>{W=w;H=h;buf=new Uint8Array(w*h*4)}
let dx=0,dy=0
const plot=(x,y,c,a=1)=>{x=Math.round(x)+dx;y=Math.round(y)+dy; if(x<0||y<0||x>=W||y>=H)return
 const i=(x+y*W)*4;buf.set(a<1?mix(buf.subarray(i,i+3),c,a):rgb(c),i);buf[i+3]=255}
const box=(x,y,w,h,c,a=1)=>{for(let j=y;j<y+h;j++)for(let i=x;i<x+w;i++)plot(i,j,c,a)}
const line=(x,y,X,Y,c,a=1)=>{let l=Math.max(1,Math.ceil(Math.max(Math.abs(X-x),Math.abs(Y-y))));for(let i=0;i<=l;i++)plot(x+(X-x)*i/l,y+(Y-y)*i/l,c,a)}
const spot=(x,y,w,h,c,a=1)=>{for(let j=-h;j<=h;j++)for(let i=-w;i<=w;i++)if(i*i*h*h+j*j*w*w<=w*w*h*h)plot(i+x,j+y,c,a)}
const save=(name,zoom=1)=>{const img=new PNG({width:W*zoom,height:H*zoom})
 for(let i=0;i<img.width*img.height;i++){let p=4*(Math.floor(i%img.width/zoom)+W*Math.floor(i/img.width/zoom));img.data.set(buf.subarray(p,p+4),i*4)}
 fs.writeFileSync(name,PNG.sync.write(img))}
const out='app/src/main/'
start(W,H)
let grad=[[0,'21184d'],[19,'463192'],[41,'7651d1'],[52,'a964da'],[69,'f88caf'],[78,'ffc798'],[108,'7d529e'],[119,'252255']]
for(let y=0;y<H;y++){
 let i=grad.findIndex(p=>p[0]>y),[a,c]=grad[i-1],[b,d]=grad[i]
 let sky=mix(c,d,(y-a)/(b-a))
 for(let x=0;x<W;x++){
  let col=mix(sky,'ff89a7',.36*Math.max(0,1-Math.hypot((x-172)*.48,y-61)/74))
  col=mix(col,'161842',Math.abs(x-162)**2/76000)
  let r=Math.hypot(x-196,y-29)
  plot(x,y,mix(col,'ffcfca',.25*Math.pow(clip(1-r/34),2)+.18*clip(1-r/17)))
 }
}
function star(x,y,sz,c){
 line(x-sz+1,y,x+sz-1,y,c,.94);line(x,y-sz,x,y+sz,c,.86);plot(x,y,'fffce0')
 if(sz>1)for(let s of [-1,1])for(let t of [-1,1])plot(x+s,y+t,c,.48)
}
for(let i=0;i<164;i++)plot(n(0,W),n(0,54),'fff8f1',rand()*.65+.12)
for(let [x,y,a] of [[15,29,1],[144,29,2],[235,14,1],[75,38,1],[174,19,1],[311,28,2],[284,9,1],[48,17,1],[109,13,1],[223,32,1],[99,48,1]])star(x,y,a,'ffefed')
for(let [x,y,l] of [[128,17,25],[81,26,13],[232,27,19],[263,16,8]]){
 for(let i=0;i<l;i++){plot(x+i,y-i*.43,'ffe3de',1-i/l);plot(x+i,y+1-i*.43,'ff99bf',.48*(1-i/l))}plot(x,y,'ffffff')
}
// A crescent, warm at the tip, with quiet bands of light
for(let i=-11;i<12;i++)for(let j=-12;j<12;j++)if(i*i+j*j<=108&&(i-5)**2+(j+4)**2>84)plot(196+i,29+j,mix('fff9c9','ffc4a0',j/17))
star(201,25,2,'fffade')
function cloud(cx,cy,w,h,top,face,bottom){
 let last=0
 const puffs=Array.from({length:10},()=>[n(-w,w),n(5,Math.round(w*.52)),n(1,h)])
 for(let x=-w;x<=w;x++){
  let level=Math.max(0,...puffs.map(([p,r,v])=>v*Math.sqrt(clip(1-((x-p)/r)**2))))
  let height=Math.round(level*(1-(x/w)**2))
  if(height<1)continue
  let y=cy-height
  box(cx+x,y,1,height,face,.92)
  box(cx+x,y,1,1+(last<height-1?1:0),top,.87)
  if(height>3)box(cx+x,cy-2,1,2,bottom,.79)
  last=height
 }
 for(let k=0;k<8;k++)box(cx+n(-w,w),cy+n(0,3),n(2,Math.max(2,w/2)),1,bottom,.62)
}
cloud(24,43,59,18,'a174e3','6441ae','9758cf')
cloud(331,43,49,20,'9e6ade','693ba9','8a4cbb')
cloud(231,49,33,8,'e28be1','af5bc9','ff96c6')
cloud(92,53,47,8,'e08fe5','a455c9','dc71ca')
cloud(164,57,24,6,'ffa0d8','d96fca','ffa0c2')
cloud(47,64,69,16,'ff9ace','c764c1','fd7fae')
cloud(316,62,70,17,'f48cca','b262c3','fe91b8')
cloud(115,66,34,6,'ffa8b1','eb81a8','ffbba6')
for(let k=0;k<35;k++)box(n(0,335),n(60,79),n(3,19),1,'ffcdc7',.37)
function range(points,c) {
 for(let i=1;i<points.length;i++){
  let [u,v]=points[i-1],[a,b]=points[i]
  for(let x=u;x<=a;x++){let y=Math.round(v+(b-v)*(x-u)/(a-u)+Math.sin(x*.72)*.67);box(x,y,1,H-y,c)}
 }
}
range([[0,51],[26,68],[49,59],[97,75],[121,69],[157,81],[192,73],[217,76],[259,60],[296,61],[336,48]],'a55caa')
range([[0,62],[20,71],[51,64],[74,78],[118,74],[157,85],[173,82],[192,83],[231,69],[259,66],[274,57],[336,71]],'794190')
function building(x,y,w,face,edge,light,rate,near=0){
 box(x,y,w,H-y,face);box(x+w-2,y,2,H-y,edge)
 box(x,y,w,1,edge);if(rand()>.36)box(x+1,y-n(1,3),Math.floor(w*.5),3,face)
 if(rand()>.73){let s=n(3,11);line(x+2,y,x+2,y-s,face);plot(x+2,y-s,'ff989f')}
 for(let a=x+1;a<x+w-2;a+=2+near)for(let b=y+2;b<H;b+=3+near)if(rand()<rate)box(a,b,1+near,1,rand()>.35?light:'ffc093',rand()*.86+.14)
}
for(let i=-4;i<W;){let w=n(4,11);building(i,n(72,87),w,'673a92','905296','ef8ccc',.4);i+=w}
for(let i=-5;i<W;){let w=n(7,15);building(i,n(77,94),w,'3b296d','66438e','d781f4',.47);i+=w}
building(91,61,12,'3c2773','7249a3','ffa9df',.57)
box(94,57,7,5,'492b7f');line(97,57,97,48,'3a2172');plot(97,48,'ffb6b9')
building(193,71,10,'392767','54357d','e495ee',.44)
building(217,64,13,'372870','6442a0','e690ea',.45)
for(let i=-7;i<W;){let w=n(10,21);building(i,n(86,102),w,'211d4d','3d3072','bc8af5',.48,1);i+=w}
building(47,79,24,'282052','413478','b881ff',.53,1)
building(22,72,16,'17173a','362458','b681ff',.36,1)
for(let i=-3;i<W;){let w=n(12,22);building(i,n(98,115),w,'131329','2d254d','9577f7',.32,1);i+=w}
// Lines and posts in silhouette frame the negative space
const ink='111226'
for(let [x,top] of [[21,39],[128,82],[327,24]]){
 box(x,top,2,110,ink);box(x-8,top+4,18,2,ink);box(x-6,top+10,15,1,ink)
 for(let off of [-6,-3,4,8])box(x+off,top+2,1,3,ink)
 line(x-5,top+5,x,top+10,ink);line(x+6,top+5,x+1,top+10,ink)
}
for(let [x,y,a,b,h] of [[-25,24,15,42,6],[15,42,122,85,11],[24,42,132,85,14],[26,48,134,91,16],[132,85,335,27,19],[121,85,323,27,20],[133,91,331,34,27]]){
 for(let j=x;j<=a;j++){let t=(j-x)/(a-x);plot(j,y+(b-y)*t+4*h*t*(1-t),ink,.93)}
}
box(215,101,124,16,'141225');box(212,100,124,3,'100f24');box(212,99,124,1,'9365d0')
for(let x=213;x<W;x+=23){box(x,102,19,1,'3e2d5a');box(x+18,100,1,2,'211731')}
box(214,104,121,2,'0d0c20')
// cat stretched on roof with its tail curled up
const black='0e0e1e', purple='2a2252', lilac='7452aa', rim='b979de', lime='c2fd65'
function bold(x,y,a,b,r,c){for(let j=0;j<=1;j+=.03)spot(Math.round(x+(a-x)*j),Math.round(y+(b-y)*j),r,r,c)}
// A closed 72-frame cycle. Only the 88x80 area around the cat changes.
// Keep dimensions, columns and 80 ms frame duration in sync with NightView.
const skyline=buf.slice()
let still
const strip=new PNG({width:88*9,height:80*8})
function cat(f) {
 const t=f*Math.PI/36
 const sway=.8*Math.sin(t*2)+.2*Math.sin(t),curl=Math.cos(t*2-.55+.24*Math.cos(t))
 // All tail points move around a fixed hip. Trace the outline before the fill.
 let tail=[[274,94],[284,95],[291,94-sway],[296-sway,91-sway*2],
           [299-3*sway,86-3*sway],[300-5*sway,81-3*sway],
           [302-6*sway-2*curl,78-4*sway],[305-6*sway-4*curl,77-4*sway+2*curl]]
 for(let [off,c] of [[-1,lilac],[0,black]]){
  for(let j=1;j<tail.length;j++)bold(tail[j-1][0],tail[j-1][1]+off,tail[j][0],tail[j][1]+off,3,c)
 }
spot(267,88,16,12,purple);spot(265,89,16,12,black);box(249,83,24,17,black)
spot(257,97,14,3,black);spot(274,96,10,4,black)
line(251,91,251,96,purple);line(258,94,258,99,purple);line(258,99,262,99,'565085')
for(let [x,y,w] of [[245,97,7],[254,97,4],[270,97,5]])box(x,y,w,3,'191735')
line(275,83,279,89,lilac);line(278,84,280,89,'443365')
// Bob on the beat, look up, flick an ear and blink twice.
 const look=f>=28 && f<47
 const blink=[0,2,4,4,1,0][f-13] || [1,4,4,2][f-54] || 0
 dx=Math.round(Math.sin(3*t)*.65)+(look?2:0)
 dy=Math.round(1.6*Math.sin(6*t)+.7*Math.sin(t*2))-(look?1:0)
 const flick=([1,3,5,3,1][f-34]||[1,3,1][f-40]||0)

 for(let [x,s] of [[245,1],[272,-1]]){
  for(let j=0;j<16;j++){
   let l=x-s*Math.floor(j*.18)+(s<0?Math.round(flick*(15-j)/15):0);let r=l+s*(Math.floor(j*.92)+2)
   line(l,42+j,r,42+j,black);plot(l,42+j,rim);plot(r,42+j,purple)
   if(j>4&&j<14)line(l+s*2,42+j,r-s*3,42+j,'654379')
  }
 }
 spot(258,65,21,17,black);box(241,56,35,17,black);box(246,76,23,5,black)
 box(247,51,21,5,black)
 // headband
 for(let r=0;r<4;r++)for(let i=0;i<2.8;i+=.02){let x=Math.round(260+21*Math.cos(i)),y=Math.round(65-(20-r)*Math.sin(i));plot(x,y,[rim,purple,'191529',black][r])}
 box(255,45,11,1,'c59af9');box(255,46,11,1,'6250af')
 // earcups
 for(let x of [235,270]){
  let w=x==235?6:13
  box(x,62,w,12,black);box(x+2,59,w-3,18,black)
  box(x+1,63,w-2,10,purple);box(x+2,61,w-4,14,lilac);box(x+3,62,w-5,12,'33266b')
  box(x+2,60,w-4,1,rim)
  if(x==270){box(x+5,64,5,8,black);box(x+7,65,2,5,lime);box(x+6,68,4,1,lime);plot(x+7,66,'f0ffce')}
 }
 for(let x of [245,260]){
  x+=look?2:0
  let y=65+(blink>>1)-(look?1:0)
  box(x,y,5,6-blink,'365140');box(x,y,4,5-blink,lime)
  if(blink<3)box(x+1,y,2,1,'f7ffe2')
  else {plot(x-1,y+1,lime);plot(x+4,y+1,lime)}
  box(x-1,71,6,1,purple)
 }
 plot(253,72,'e8acb1');plot(254,72,'e8acb1')
 line(241,72,235,70,'59407b');line(243,74,236,75,'59407b')
 line(250,79,267,79,purple);box(250,80,17,2,'9fdb65');box(255,81,4,3,lime)
 dx=dy=0
 for(let shift of [0,18]){
  let u=(f+shift+4)%36/36
  let x=Math.round(289+16*u+1.9*Math.sin(2*u*Math.PI)),y=Math.round(58-27*u)
  let a=clip(6*Math.min(u,1-u)),c=shift?'fff8dc':'dcff86'
  box(x,y,1,6,c,a);box(x-2,y+5,3,2,c,a);box(x,y,3,1,c,a);plot(x+2,y+1,c,a)
 }
 if(f>=27 && f<45){
  let x=233+Math.round(4*Math.sin(t*3)),y=43-Math.floor((f-27)*.62)
  star(x,y,f<31||f>40?1:2,'fff9da')
 }
}
for(let f=0;f<72;f++){
 buf.set(skyline)
 cat(f)
 if(!f) {
  still=buf.slice()
  save(out+'assets/night.png')
  if(process.env.LOOK)save(process.env.LOOK,4)
 }
 const ox=f%9*88, oy=Math.floor(f/9)*80
 for(let j=0;j<80;j++){
  const src=((24+j)*W+228)*4
  // Store only changes over the still skyline. Each cel works independently.
  const dest=((oy+j)*strip.width+ox)*4
  strip.data.fill(0,dest,dest+88*4)
  for(let i=0;i<88*4;i+=4){
   let a=src+i
   if(buf[a]!=still[a]||buf[a+1]!=still[a+1]||buf[a+2]!=still[a+2])
    strip.data.set(buf.subarray(a,a+4),dest+i)
  }
 }
}
fs.writeFileSync(out+'assets/cat.png',PNG.sync.write(strip))
// Brand glyph
const logo=[
'     ########     ',
'   ###      ###   ',
'  ##          ##  ',
'  #  #      #  #  ',
' ##  ##    ##  ## ',
' #   ########   # ',
'### ########## ###',
'### ##  ##  ## ###',
'### ##  ##  ## ###',
'### ########## ###',
' ##  ########  ## ',
'          #    #  ',
'         #######  ']
function stamp(x,y,c){logo.forEach((s,j)=>[...s].forEach((a,i)=>{if(a=='#')plot(x+i,y+j,c)}))}
start(18,16);stamp(0,1,lime);save(out+'assets/brand.png',8)
start(36,36);stamp(9,11,black);save(out+'res/drawable/headset.png',12)
start(32,32);box(0,0,32,32,lime);stamp(7,9,black);save('art/larp.png',32)

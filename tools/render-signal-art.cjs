#!/usr/bin/env node
// Draw original geometric scenery for the TV QA fixture. No external fonts,
// images, network, or third-party artwork. Actual assets are shipped with SHA-256
// digests; the WebP encoder can emit different bytes between Chromium builds.
'use strict';
const fs=require('node:fs');
const path=require('node:path');
const {createHash}=require('node:crypto');
const {chromium}=require('playwright');
const target=process.argv[2];
if(!target || !path.isAbsolute(target))throw Error('Provide an absolute, new QA output directory.');
fs.mkdirSync(target,{recursive:false});

async function draw(spec) {
  const [width,height,tall]=spec;
  const canvas=document.createElement('canvas');
  canvas.width=width;canvas.height=height;
  const c=canvas.getContext('2d',{alpha:false});
  const sceneWidth=tall?600:1600;
  c.scale(width/sceneWidth,height/900);
  let seed=394168;
  const rand=()=>((seed=(Math.imul(seed,1664525)+1013904223)>>>0)/4294967296);
  const line=(x1,y1,x2,y2,color,w=1)=>{
    c.beginPath();c.moveTo(x1,y1);c.lineTo(x2,y2);c.strokeStyle=color;c.lineWidth=w;c.stroke();
  };
  const dot=(x,y,r,color)=>{
    c.fillStyle=color;c.beginPath();c.arc(x,y,r,0,2*Math.PI);c.fill();
  };
  const poly=(pts,color)=>{
    c.fillStyle=color;c.beginPath();
    for(let i=0;i<pts.length;i+=2)i?c.lineTo(pts[i],pts[i+1]):c.moveTo(pts[i],pts[i+1]);
    c.closePath();c.fill();
  };
  const ramp=(x,y,X,Y,stops)=>{
    const g=c.createLinearGradient(x,y,X,Y);
    for(const [at,color]of stops)g.addColorStop(at,color);
    return g;
  };
  const glow=(x,y,r,rgb,alpha)=>{
    const g=c.createRadialGradient(x,y,0,x,y,r);
    g.addColorStop(0,'rgba('+rgb+','+alpha+')');
    g.addColorStop(1,'rgba('+rgb+',0)');
    dot(x,y,r,g);
  };

  const sun=tall?214:1130, tower=tall?420:1330;
  const horizon=488, roof=tall?296:353;
  c.fillStyle=ramp(0,0,0,horizon,[[0,'#06152e'],[.31,'#13335a'],[.64,'#28647e'],[.84,'#e29972'],[1,'#ffe5ad']]);
  c.fillRect(0,0,sceneWidth,horizon);
  for(let i=0;i<(tall?110:294);i++)dot(rand()*sceneWidth,rand()*328,.25+rand()*1.1,'rgba(205,237,246,'+(.12+rand()*.82)+')');
  for(let i=0;i<54;i++){
    const x=rand()*sceneWidth, y=165+rand()*234, w=40+rand()*188;
    poly([x-w,y,x+w,y-5,x+w*.5,y+4,x-w*.47,y+4],'rgba(255,210,186,'+(rand()*.085)+')');
  }
  glow(sun,395,248,'255,180,108',.57);
  dot(sun,397,tall?80:64,ramp(0,319,0,460,[[0,'#fff9d5'],[1,'#ffc88d']]));
  for(let layer=0;layer<3;layer++){
    const pts=[-10,horizon];
    const step=tall?28:44;
    for(let x=-10;x<sceneWidth+step;x+=step){
      const slope=Math.min(1,Math.abs(x-sun)/250);
      pts.push(x,451+layer*14-(35+rand()*64)*slope+rand()*10);
    }
    pts.push(sceneWidth+step,horizon);
    poly(pts,['#a67e7d','#735c70','#374a5f'][layer]);
  }
  c.fillStyle=ramp(0,horizon,0,900,[[0,'#47798b'],[.26,'#165571'],[.78,'#0d2f48'],[1,'#08172d']]);
  c.fillRect(0,horizon,sceneWidth,900-horizon);
  for(let i=0;i<(tall?480:1260);i++){
    const x=rand()*sceneWidth,y=horizon+Math.pow(rand(),1.5)*404;
    line(x,y,x+8+rand()*62,y-rand()*2,'rgba(127,215,209,'+(.035+rand()*.23)+')',.4+rand()*1.7);
  }
  for(let i=0;i<165;i++){
    const y=492+Math.pow(rand(),1.4)*290,t=(y-492)/290;
    const mid=sun+(rand()-.5)*(65+130*t),w=(rand()+.1)*(46+40*t);
    line(mid-w/2,y,mid+w/2,y-rand()*3,'rgba(255,216,156,'+(.2+rand()*.67)*(1-t)+')',1+rand()*3);
  }
  for(let i=0;i<4;i++) {
    const x=tower-100-rand()*78,y=286+rand()*54;
    line(x-6,y-2,x,y+2,'#263956',1.8);line(x,y+2,x+7,y-1,'#263956',1.8);
  }
  c.save();c.translate(tower,roof);
  if(tall)c.scale(1.12,1.12);
  const bridge=tall?200:154;
  // A lighthouse cut from two planes, and a horizontal beam crossing the inlet.
  const beam=ramp(-395,0,0,0,[[0,'rgba(255,240,184,0)'],[1,'rgba(255,242,194,.68)']]);
  poly([-390,-36,0,1,0,10,-392,31],beam);
  for(let i=0;i<3;i++){
    c.beginPath();c.arc(0,7,37+14*i,-.92,.92);c.lineWidth=2.4;
    c.strokeStyle='rgba(255,235,172,'+(.74-.16*i)+')';c.stroke();
  }
  poly([-22,bridge,-12,18,12,18,22,bridge],'#f2d7ac');
  poly([0,bridge,0,18,12,18,22,bridge],'#476679');
  poly([-13,43,-15,71,16,71,14,43],'#ba5f50');
  poly([0,43,0,71,16,71,14,43],'#814354');
  c.fillStyle='#142640';c.fillRect(-19,15,38,6);c.fillRect(-13,-3,26,19);
  poly([-18,-3,0,-18,18,-3],'#102039');
  line(0,-18,0,-31,'#14283b',2);
  for(let i=-1;i<=1;i++){c.fillStyle='#ffdf89';c.fillRect(i*7-3,0,6,13);}
  for(let i=0;i<3;i++){c.fillStyle='#234358';c.fillRect(-8,83+i*21,4,9);}
  line(-20,10,-20,20,'#132840',1.6);line(20,10,20,20,'#132840',1.6);
  line(-20,10,20,10,'#132840',1.4);
  glow(-1,7,60,'255,207,113',.8);glow(0,7,19,'255,224,128',.88);
  c.restore();
  const rise=tall?503:496;
  poly([tower-164,606,tower-124,570,tower-76,562,tower-45,rise+10,tower-18,rise,tower+50,rise-15,tower+85,rise-3,
        sceneWidth+5,rise-72,sceneWidth+5,900,tower+148,900,tower+59,747,tower+118,670,tower+46,635,tower-85,630],'#112c42');
  poly([tower-84,596,tower-46,rise+15,tower-31,rise+9,tower-58,567,tower-14,544],'#365064');
  poly([tower-56,606,tower+65,550,tower+12,601,sceneWidth,530,sceneWidth,900,tower+56,900,tower-16,696,tower+83,636],'#0a1c33');
  for(let i=0;i<40;i++)line(tower-170+rand()*167,634+rand()*37,tower-88+rand()*104,634+rand()*37,'rgba(177,234,219,.13)',1.2);
  // A distant skiff is a scale reference for the beacon.
  const hull=sun-(tall?107:148);
  c.save();c.translate(hull,558);if(tall)c.scale(1.15,1.15);
  poly([-33,0,29,-4,17,6,-22,6],'#102940');line(-2,0,-2,-63,'#17324a',2.4);
  poly([1,-55,19,-10,1,-7],'#f2d6ab');poly([-7,-43,-23,-7,-7,-7],'#d5af94');
  line(-44,11,35,10,'rgba(161,228,220,.6)',1.6);c.restore();
  return canvas.toDataURL('image/webp',.94).split(',')[1];
}

(async()=>{
  const browser=await chromium.launch({headless:true,executablePath:process.env.LITEFLIX_CHROME_PATH||undefined,
    args:['--disable-background-networking','--disable-gpu']});
  try{
    const page=await browser.newPage();
    await page.route('**/*',route=>route.abort());
    for(const [name,w,h,tall] of [['wide',1920,1080,false],['uhd',3840,2160,false],['cover',720,1080,true]]){
      const b=Buffer.from(await page.evaluate(draw,[w,h,tall]),'base64');
      if(b.toString('ascii',8,12)!=='WEBP')throw Error('Wrong encoder');
      const filename='tide-v1-'+name+'.webp';
      fs.writeFileSync(path.join(target,filename),b,{flag:'wx'});
      console.log(filename,w,h,b.length,createHash('sha256').update(b).digest('hex'));
    }
  } finally {await browser.close();}
})().catch(e=>{console.error(e.message);process.exitCode=1;});

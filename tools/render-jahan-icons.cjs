// Jahan Net original service illustration set. Coordinates are normalized to 100 units.
const fs=require('fs'),path=require('path'),sharp=require(process.argv[2]||'sharp');
const dir='designs/jahan-icons',app='app/src/main/res/drawable-nodpi',web='backend/web/assets';
fs.mkdirSync(dir,{recursive:true});
const entries={sky:['a1faff','19aafa','194ccd','152c88'],violet:['f4beff','b16bff','7232d8','341580'],ice:['ffffff','e7f2ff','aac8f4','6685b3'],deep:['788bc5','304677','1d2954','0c1631'],gold:['fff9ac','ffcc42','fb8513','b64906'],rose:['ffc3e3','ff648c','ee2454','981332'],jade:['bbffd9','2bdbac','009e88','06606e'],red:['ffe5aa','ff8a40','ee3736','a61038'],aqua:['e3ffff','6ef7fa','0ec2df','1765d1']};
const defs=Object.entries(entries).map(([id,a])=>['','r'].map(r=>'<'+(r?'radialGradient cx="30%" cy="17%" r="90%"':'linearGradient x1=".27" y1="0" x2=".6" y2="1"')+' id="'+id+r+'">'+a.map((c,i)=>'<stop offset="'+[0,.34,.78,1][i]+'" stop-color="#'+c+'"/>').join('')+'</'+(r?'radial':'linear')+'Gradient>').join('')).join('')+'<radialGradient id="shade"><stop stop-color="#15296c" stop-opacity=".3"/><stop offset="1" stop-color="#132456" stop-opacity="0"/></radialGradient>';
const fill=c=>c.startsWith('#')||c==='none'?c:'url(#'+c+')',g=(t,s)=>'<g transform="'+t+'">'+s+'</g>',alpha=(o,s)=>'<g opacity="'+o+'">'+s+'</g>',p=(d,c)=>'<path d="'+d+'" fill="'+fill(c)+'"/>',l=(d,c,w=3)=>'<path d="'+d+'" fill="none" stroke="'+fill(c)+'" stroke-width="'+w+'" stroke-linecap="round" stroke-linejoin="round"/>',e=(x,y,w,h,c)=>'<ellipse cx="'+x+'" cy="'+y+'" rx="'+w+'" ry="'+h+'" fill="'+fill(c)+'"/>',c=(x,y,r,k)=>e(x,y,r,r,k),r=(x,y,w,h,b,k)=>'<rect x="'+x+'" y="'+y+'" width="'+w+'" height="'+h+'" rx="'+b+'" fill="'+fill(k)+'"/>',W='#ffffff',B='#13295e',shine=(d)=>alpha(.68,l(d,W,1.8)),ball=(x,y,a,k)=>c(x,y,a,k+'r')+alpha(.48,e(x-.32*a,y-.58*a,.36*a,.14*a,W)),move=(x,y,z,s)=>g('translate('+x+' '+y+') scale('+z+')',s);
const coin=(x,y,z=1)=>move(x,y,z,e(0,5,14,6,'gold')+r(-14,0,28,5,0,'gold')+e(0,0,14,6,'gold')+e(0,0,12,4.7,'#ffec82')+e(0,0,10,3.8,'gold')+shine('M-11 5v2 M-8 6v2 M-5 7v2')),stack=(x,y,z)=>coin(x,y,z)+coin(x,y-6*z,z)+coin(x,y-12*z,z);
const globe=(k='sky')=>c(45,42,33,k+'r')+alpha(.62,l('M13 42h64M20 22Q45 33 70 22M20 62Q45 51 70 62M45 10C21 20 21 64 45 74C69 64 69 20 45 10V10',W,1.9))+shine('M18 30Q23 17 38 14');
const wifi=(k='sky')=>l('M14 54Q40 30 66 54M24 65Q40 50 56 65',B,10)+l('M14 52Q40 28 66 52M24 63Q40 48 56 63',k,9)+shine('M15 50Q39 29 65 50M25 61Q40 48 55 61')+ball(40,76,6.6,k);
const chat=(x,y,k,z=1)=>move(x,y,z,p('M8 0H30Q40 0 40 10V20Q40 30 30 30H18L8 37V30Q0 30 0 21V10Q0 0 8 0',k+'r')+shine('M4 8Q5 3 12 3H28')+[11,20,29].map(x=>c(x,15,2.7,W)).join(''));
const phone=k=>p('M11 23Q12 14 22 11Q28 9 32 15L42 30Q45 36 39 40L33 45Q39 58 54 65L60 57Q64 53 69 56L85 66Q92 70 88 78L83 86Q78 94 64 90C36 82 12 54 11 23',k)+shine('M15 23Q16 17 23 15Q26 14 28 18L36 30M61 61Q64 58 68 61L82 69');
const star=(k='gold')=>p('M50 8Q53 8 55 13L65 33L87 36Q95 37 90 44L73 60L77 83Q78 91 70 87L50 76L29 87Q21 91 23 83L27 60L10 44Q5 37 13 36L35 33L45 13Q47 8 50 8',k)+alpha(.4,p('M50 12V53L14 40L37 36Z',W))+alpha(.3,p('M50 53L73 83L50 73Z',B));
const diamond=p('M5 38L23 14H77L95 38L50 88Z','sky')+p('M5 38L23 14L33 38L50 14L67 38L77 14L95 38Z','aqua')+p('M33 38H67L50 88Z','violet')+alpha(.76,p('M23 14H50L33 38Z M67 38L77 14H50Z',W))+l('M7 38H93M33 38L50 84L67 38','#b0ffff',1.8);
const heart='M50 87C43 79 9 58 9 34C9 10 36 5 50 24C64 5 91 10 91 34C91 58 57 79 50 87';
const paper=r(19,12,62,76,12,'deep')+r(16,8,62,76,12,'ice')+r(22,13,51,65,8,W)+r(33,6,30,12,5,'sky')+l('M31 31H62M31 42H54M31 53H46','#739acb',4);
const arrows=(k,m)=>l('M12 35H81L66 20M88 65H19L34 80',B,13)+l('M12 33H81L66 18',k,12)+l('M88 63H19L34 78',m,12)+shine('M14 30H72M27 60H85');
const spark=(x,y,z)=>move(x,y,z,p('M0 -10Q0 0 8 0Q0 0 0 10Q0 0 -8 0Q0 0 0 -10','gold'));
const check=ball(71,69,21,'jade')+l('M60 69L68 77L82 61',W,5);
const icons={
internet:move(8,0,.91,globe())+wifi('sky')+stack(75,77,1.12),
voice:move(1,11,.88,phone('sky'))+chat(58,22,'jade',.86)+chat(40,7,'sky',.86),
social:move(2,7,.99,globe('violet'))+l('M12 36Q-5 58 40 74Q92 93 86 55','aqua',4)+chat(57,9,'jade',.8)+move(2,8,.35,p(heart,'rose'))+ball(72,73,11,'gold')+spark(10,61,.64),
recharge:g('rotate(7 52 50)',r(20,6,58,87,13,'deep')+r(23,5,53,85,11,'ice')+r(26,9,47,77,8,'sky')+r(39,9,21,5,3,B)+r(41,81,18,2,1,W)+p('M53 18L31 52H46L42 74L67 39H52Z','gold')+shine('M29 37V19Q29 13 34 13'))+stack(77,81,.97),
sms:chat(32,10,'violet',1.45)+chat(7,33,'sky',1.62)+ball(77,71,12,'jade')+l('M71 71l4 4 8-9',W,3),
international:move(18,-1,.91,globe('jade'))+move(1,18,.82,phone('red'))+l('M56 35Q68 37 69 49M55 23Q80 25 81 49','#ffbe22',5),
games:p('M10 41C18 14 32 23 43 24H57C72 21 86 18 92 44L97 73Q97 93 82 85L65 67H35L18 85Q3 93 3 73Z','deep')+p('M10 42C16 20 26 19 42 23H58C75 17 86 21 91 43L96 71Q97 86 84 80L64 61H36L16 80Q3 86 5 71Z','ice')+r(18,39,24,8,3,B)+r(26,31,8,24,3,B)+ball(71,34,4.8,'rose')+ball(80,43,4.8,'sky')+ball(71,52,4.8,'jade')+ball(62,43,4.8,'gold')+ball(39,59,6,'deep')+ball(58,59,6,'deep')+coin(48,77,.9),
tools:g('rotate(-10 48 50)',r(9,12,70,72,16,'sky')+r(12,10,65,68,15,'ice')+['violet','gold','sky','jade'].map((k,i)=>r(19+27*(i%2),17+27*(i>>1),24,24,7,k)).join(''))+g('rotate(38 68 62)',r(61,44,14,53,6,'deep')+p('M60 54Q43 44 58 27V39L68 45L78 39V27Q93 44 76 54L74 79H62Z','ice')+c(68,85,3,W)),
digital:r(13,25,74,60,12,'violet')+l('M32 36V28Q32 6 50 6Q68 6 68 28V36','gold',7)+move(27,30,.46,star())+spark(86,19,.7),
gift:r(15,35,70,52,8,'violet')+r(9,29,82,20,6,'rose')+r(43,30,14,57,2,'gold')+l('M48 29C15 29 18 2 34 10Q45 16 48 29M52 29C85 29 82 2 66 10Q55 16 52 29','gold',7)+shine('M13 34H39M60 34H84'),
transfer:g('rotate(-12 50 50)',r(13,25,71,51,8,'jade')+r(18,30,61,41,6,'#a2ffe5')+c(48,51,14,'jade'))+move(0,-2,1,arrows('sky','violet')),
wifi:g('rotate(-8 50 50)',r(6,22,87,62,10,'deep')+r(6,18,87,62,10,'violet')+r(14,26,20,14,4,'gold')+l('M15 68H43',W,4)+move(27,8,.81,wifi('aqua'))),
wallet:g('rotate(-21 48 41)',r(20,14,59,45,7,'jade')+r(26,19,45,31,5,'#99f7c3')+c(47,35,9,'jade'))+r(8,29,79,59,13,'deep')+r(8,26,79,57,12,'sky')+r(56,42,37,26,8,'ice')+ball(67,55,5,'deep')+shine('M13 39Q13 31 21 31H76'),
receipt:paper+check,orders:paper+r(30,58,29,12,3,'sky')+g('rotate(29 76 58)',r(70,22,13,51,5,'gold')+p('M70 69H83L76 85Z','deep')),
report:r(9,57,20,32,5,'sky')+r(39,41,20,48,5,'violet')+r(69,26,20,63,5,'jade')+l('M10 42L36 24L49 28L78 8H65M78 8L76 18','gold',6),
transactions:arrows('aqua','gold'),
stars:star()+spark(84,19,.9)+spark(11,70,.7),premium:ball(50,50,43,'violet')+move(16,14,.68,star('ice')),
likee:p(heart,'rose')+'<clipPath id="h">'+p(heart,W)+'</clipPath><g clip-path="url(#h)">'+p('M-5 54L62 0H80L0 71','gold')+p('M33 88L101 26V58L67 96Z','violet')+'</g>'+shine('M17 33Q17 18 33 20'),
tiktok:ball(48,45,41,'deep')+['#1eeffa','#ff2761',W].map((k,i)=>move(i*2-2,i*2-2,1,l('M45 49C23 43 22 76 42 69Q53 66 53 55V21Q56 37 70 37',k,8))).join('')+stack(75,79,1),
imo:move(5,1,.9,diamond)+chat(41,51,'sky',1.18)+spark(15,14,.8),
freefire:move(0,4,.93,diamond)+p('M69 90Q48 81 65 58Q67 70 72 66Q78 53 74 42C107 72 89 91 69 90','red')+p('M77 88Q67 81 78 68Q78 76 84 76Q87 83 77 88','gold'),
cod:p('M50 5L88 20V54Q86 75 50 94Q14 75 12 54V20Z','gold')+p('M50 13L80 25V52Q78 68 50 85Q22 68 20 52V25Z','deep')+move(25,18,.5,star())+l('M32 55L50 66L68 55','#ffbd27',6),
pubg:p('M12 59V42Q14 10 48 10Q84 10 87 46V66L67 70L56 52H23V65H12Z','deep')+p('M18 40Q22 12 50 13Q76 14 81 40Z','ice')+r(9,36,81,11,4,'deep')+r(21,46,57,21,5,'gold')+r(24,49,51,15,4,'deep')+shine('M30 53H61')+stack(64,78,1.12)+coin(36,80,.97)
};
async function run(){
 const sheet=[];
 for(const [name,art] of Object.entries(icons)){
 const src='<svg xmlns="http://www.w3.org/2000/svg" width="512" height="512" viewBox="0 0 100 100"><defs>'+defs+'</defs>'+e(50,89,44,9,'shade')+art+'</svg>';
 const key='jn_'+name;fs.writeFileSync(dir+'/'+key+'.svg',src);
 const data=await sharp(Buffer.from(src),{density:216}).resize(512,512).webp({quality:96,alphaQuality:100,effort:5}).toBuffer();
 fs.writeFileSync(app+'/'+key+'.webp',data);fs.writeFileSync(web+'/'+key+'.webp',data);
 const n=sheet.length;sheet.push({input:await sharp(data).resize(112).png().toBuffer(),left:(n%5)*136+12,top:Math.floor(n/5)*136+12});
 }
 await sharp({create:{width:680,height:Math.ceil(sheet.length/5)*136,channels:4,background:'#f3f7ff'}}).composite(sheet).png().toFile('build/release30-private/icons.png');
 console.log('rendered',sheet.length);
}
run().catch(e=>{console.error(e);process.exitCode=1});

"""Render the Chinese source report and measured results using embedded CJK font."""
import re
from pathlib import Path
from xml.sax.saxutils import escape
from reportlab.lib import colors
from reportlab.lib.enums import TA_LEFT
from reportlab.lib.styles import ParagraphStyle
from reportlab.lib.pagesizes import A4
from reportlab.pdfbase import pdfmetrics
from reportlab.pdfbase.ttfonts import TTFont
from reportlab.platypus import SimpleDocTemplate, Paragraph, Spacer, Table, TableStyle, PageBreak, Image, KeepTogether

ROOT=Path(__file__).resolve().parents[1]
OUT=ROOT/'output/pdf';OUT.mkdir(parents=True,exist_ok=True)
pdfmetrics.registerFont(TTFont('CJK','/usr/share/fonts/truetype/droid/DroidSansFallbackFull.ttf'))
pdfmetrics.registerFont(TTFont('Latin','/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf'))
styles={
 'body':ParagraphStyle('body',fontName='CJK',fontSize=9.6,leading=15.3,spaceAfter=7,wordWrap='CJK'),
 'h1':ParagraphStyle('h1',fontName='CJK',fontSize=21,leading=29,spaceAfter=18,textColor=colors.HexColor('#123055'),wordWrap='CJK'),
 'h2':ParagraphStyle('h2',fontName='CJK',fontSize=13.2,leading=21,spaceBefore=13,spaceAfter=8,keepWithNext=True,textColor=colors.HexColor('#123055'),wordWrap='CJK'),
 'h3':ParagraphStyle('h3',fontName='CJK',fontSize=11,leading=17,spaceBefore=9,spaceAfter=6,keepWithNext=True,wordWrap='CJK'),
 'cell':ParagraphStyle('cell',fontName='CJK',fontSize=8.2,leading=12,wordWrap='CJK'),
 'small':ParagraphStyle('small',fontName='CJK',fontSize=8.5,leading=13,spaceAfter=6,wordWrap='CJK')}
def inline(s):
    s=re.sub(r'\*\*(.*?)\*\*',r'\1',s)
    s=s.replace('`','')
    return ''.join('<font name="Latin">'+escape(part)+'</font>' if not re.search(r'[\u2e80-\u9fff\uff00-\uffef]',part) else escape(part)
                   for part in re.split(r'([^\u2e80-\u9fff\uff00-\uffef]+)',s) if part)
def para(s,style='body'):return Paragraph(inline(s),styles[style])
def markdown(text):
    story=[];lines=text.splitlines();i=0
    while i<len(lines):
        line=lines[i].strip()
        if not line:i+=1;continue
        if line.startswith('|'):
            rows=[]
            while i<len(lines) and lines[i].strip().startswith('|'):
                cells=[c.strip() for c in lines[i].strip().strip('|').split('|')]
                if not all(re.fullmatch(r'[:\- ]+',c or '-') for c in cells):rows.append([para(c,'cell') for c in cells])
                i+=1
            n=len(rows[0]);table=Table(rows,colWidths=[(A4[0]-84)/n]*n,repeatRows=1,hAlign='LEFT')
            table.setStyle(TableStyle([
                ('BACKGROUND',(0,0),(-1,0),colors.HexColor('#e5edf6')),
                ('ROWBACKGROUNDS',(0,1),(-1,-1),[colors.white,colors.HexColor('#f5f7fa')]),
                ('VALIGN',(0,0),(-1,-1),'TOP'),('LEFTPADDING',(0,0),(-1,-1),5),
                ('RIGHTPADDING',(0,0),(-1,-1),5),('TOPPADDING',(0,0),(-1,-1),6),
                ('BOTTOMPADDING',(0,0),(-1,-1),6),('LINEBELOW',(0,0),(-1,0),.7,colors.HexColor('#bdccdc'))]))
            story += [KeepTogether([table]) if len(rows)<=6 else table,Spacer(1,10)];continue
        if line.startswith('# '):story.append(para(line[2:],'h1'))
        elif line.startswith('## '):story.append(para(line[3:],'h2'))
        elif line.startswith('### '):story.append(para(line[4:],'h3'))
        else:story.append(para(line))
        i+=1
    return story
def footer(c,doc):
    c.setStrokeColor(colors.HexColor('#d5dce5'));c.line(42,39,A4[0]-42,39)
    c.setFillColor(colors.HexColor('#596577'))
    p=para('空对空无人机跟随 | 调研与初步仿真 | 修订 2026-11-20','small');p.wrap(450,16);p.drawOn(c,42,23)
    c.setFont('Helvetica',8)
    c.drawRightString(A4[0]-42,26,str(doc.page))
story=[Spacer(1,90),para('无人机空对空检测与跟踪','h1'),para('算法选型与闭环仿真验证','h1'),
    para('Matrice 400 / Matrice 4E · 妙算 3 · 一领航、两至三跟随','h2'),Spacer(1,28),
    para('三种实测跟踪核心：LETrack、SGLATrack、AVTrack'),
    para('工作站：Ubuntu · NVIDIA GeForce RTX 4060 8GB'),
    para('证据等级：官方论文与源码 + 真实模型推理 + 合成RGB闭环'),Spacer(1,24),
    para('范围说明：三个算法均为单目标跟踪器；首帧使用真值框初始化。尚未实现全图无人机检测、领航身份自动关联和失跟重捕获。'),
    para('验证范围：几何成像与点质量动力学。尚未验证真实空对空数据完整测试、DJI动力学或妙算3端性能。'),
    Spacer(1,25),para('编制日期：2026-11-19　｜　修订日期：2026-11-20　｜　交付截止：2026-11-20 晚间','small'),PageBreak()]
conclusion=ROOT/'results/conclusions.md'
if conclusion.exists():story+=markdown(conclusion.read_text())+[PageBreak()]
story+=markdown((ROOT/'docs/research_report.md').read_text())
summary_text=(ROOT/'results/summary.md').read_text()
overview,detail=summary_text.split('## 分场景',1)
story+=[PageBreak()]+markdown(overview)
story += [Spacer(1,15),Image(str(ROOT/'results/comparison.png'),width=510,height=195)]
story += [PageBreak()]+markdown('## 分场景'+detail)
preview=ROOT/'results/smoke_letrack/preview.png'
if preview.exists():story += [PageBreak(),para('附：几何仿真画面示例','h2'),
    para('三个视窗分别来自三架跟随机。绿色框仅供评估；橙色框是实际神经网络输出。该画面不代表照片真实仿真。'),Image(str(preview),width=510,height=287)]
failure=ROOT/'results/review_SGLATrack_occlusion_seed2/frame_12s.png'
if failure.exists():story += [Spacer(1,16),para('遮挡后漂移样例：SGLATrack，seed=2，12秒','h2'),
    para('右上视窗：目标重新出现后，预测框仍位于云状背景上。该样例独立复跑得到相同的轨迹误差与成败结果；说明需要目标质量判断及重检测。'),Image(str(failure),width=510,height=287)]
doc=SimpleDocTemplate(str(OUT/'uav_tracking_report.pdf'),pagesize=A4,rightMargin=42,leftMargin=42,topMargin=42,bottomMargin=51,
    title='无人机空对空检测与跟踪：选型调研及闭环仿真',author='UDTA research')
doc.build(story,onFirstPage=footer,onLaterPages=footer)
print(OUT/'uav_tracking_report.pdf')

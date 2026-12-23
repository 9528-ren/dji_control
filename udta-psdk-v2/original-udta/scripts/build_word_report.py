"""Create editable Word content from the exact sources used for the PDF."""
import re
from pathlib import Path
from docx import Document
from docx.shared import Cm, Pt, RGBColor
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.enum.text import WD_ALIGN_PARAGRAPH
from docx.enum.table import WD_TABLE_ALIGNMENT, WD_CELL_VERTICAL_ALIGNMENT

ROOT=Path(__file__).resolve().parents[1]
doc=Document()
sec=doc.sections[0]
sec.page_width=Cm(21);sec.page_height=Cm(29.7)
sec.top_margin=sec.bottom_margin=Cm(1.8)
sec.left_margin=sec.right_margin=Cm(1.6)
for name,size in [('Normal',10.5),('Title',24),('Subtitle',15),('Heading 1',16),('Heading 2',12.5),('Heading 3',11)]:
    st=doc.styles[name];st.font.name='Arial';st.font.size=Pt(size);st.font.color.rgb=RGBColor(0,0,0)
    st.element.get_or_add_rPr().get_or_add_rFonts().set(qn('w:eastAsia'),'Noto Sans CJK SC')
    st.paragraph_format.space_after=Pt(6)
    st.paragraph_format.line_spacing=1.15
    if name.startswith('Heading'):st.paragraph_format.keep_with_next=True
doc.styles['Normal'].paragraph_format.widow_control=True
# The bundled default Word template has a blue Title border; remove inherited rules.
for style in doc.styles:
    for border in list(style.element.iter(qn('w:pBdr'))):
        border.getparent().remove(border)

def text(p,s):
    for chunk in re.split(r'(\*\*.*?\*\*)',s):
        bold=chunk.startswith('**') and chunk.endswith('**')
        r=p.add_run((chunk[2:-2] if bold else chunk).replace('`',''));r.bold=bold
    return p

def table(rows):
    n=len(rows[0]);t=doc.add_table(rows=0,cols=n);t.alignment=WD_TABLE_ALIGNMENT.CENTER;t.autofit=False
    # Short fields stay narrow; explanations and metric labels get more space.
    if n==3: weights=[1.1,1.15,2.5]
    elif n==4:weights=[.8,1.5,1.5,1.5]
    elif n==5:weights=[1.5,1.3,1.,1.2,2.2]
    elif n==6:weights=[1.2,1.6,1.7,1.5,1.6,1.1]
    elif n==7:weights=[1.2,.65,1.1,1.15,1.15,1.3,1.45]
    else:weights=[1]*n
    widths=[17.8*w/sum(weights) for w in weights]
    for c,w in zip(t.columns,widths):c.width=Cm(w)
    pr=t._tbl.tblPr
    borders=OxmlElement('w:tblBorders')
    for edge in ['top','left','bottom','right','insideH','insideV']:
        e=OxmlElement('w:'+edge);e.set(qn('w:val'),'single');e.set(qn('w:sz'),'4');e.set(qn('w:color'),'D9D9D9');borders.append(e)
    pr.append(borders)
    for i,items in enumerate(rows):
        row=t.add_row();rp=row._tr.get_or_add_trPr();rp.append(OxmlElement('w:cantSplit'))
        if i==0:rp.append(OxmlElement('w:tblHeader'))
        for j,(cell,s) in enumerate(zip(row.cells,items)):
            cell.width=Cm(widths[j]);cell.vertical_alignment=WD_CELL_VERTICAL_ALIGNMENT.CENTER
            cp=cell._tc.get_or_add_tcPr();mar=OxmlElement('w:tcMar')
            for edge,v in [('top',85),('bottom',85),('left',85),('right',85)]:
                el=OxmlElement('w:'+edge);el.set(qn('w:w'),str(v));el.set(qn('w:type'),'dxa');mar.append(el)
            cp.append(mar)
            if i==0:
                shade=OxmlElement('w:shd');shade.set(qn('w:fill'),'E7EDF4');cp.append(shade)
            p=text(cell.paragraphs[0],s);p.paragraph_format.space_after=Pt(0);p.paragraph_format.line_spacing=1.1
            if re.fullmatch(r'[\d./% ±−-]+',s):p.alignment=WD_ALIGN_PARAGRAPH.CENTER
            for run in p.runs:run.font.size=Pt(9);run.bold=i==0 or run.bold
    doc.add_paragraph().paragraph_format.space_after=Pt(1)

def markdown(content):
    lines=content.splitlines();i=0
    while i<len(lines):
        s=lines[i].strip();i+=1
        if not s:continue
        if s.startswith('|'):
            rows=[]
            while True:
                items=[c.strip() for c in s.strip('|').split('|')]
                if not all(re.fullmatch(r'[:\- ]+',c or '-') for c in items):rows.append(items)
                if i>=len(lines) or not lines[i].strip().startswith('|'):break
                s=lines[i].strip();i+=1
            table(rows);continue
        if s.startswith('# '):text(doc.add_paragraph(style='Heading 1'),s[2:])
        elif s.startswith('## '):text(doc.add_paragraph(style='Heading 2'),s[3:])
        elif s.startswith('### '):text(doc.add_paragraph(style='Heading 3'),s[4:])
        else:text(doc.add_paragraph(),s)

text(doc.add_paragraph(style='Title'),'无人机空对空检测、身份关联与跟踪')
text(doc.add_paragraph(style='Subtitle'),'算法调研、统一复测与联合闭环仿真')
for s in ['Matrice 400 / Matrice 4E · 妙算 3 · 一领航、两至三跟随',
    '检测候选：YOLO11n、YOLO26n-P2、RF-DETR Nano｜跟踪核心：LETrack、SGLATrack、AVTrack',
    '工作站：Ubuntu · NVIDIA GeForce RTX 4060 8GB',
    '证据等级：官方论文与源码 + DUT真实图像检测复测 + 关联蒙特卡洛 + 实际SOT推理闭环',
    '链路说明：SEARCH检测 → 多线索领航身份关联 → TRACK → COAST → REACQUIRE重捕获。',
    '边界说明：闭环中的检测候选为DUT实测参数标定的统计重放；动力学为点质量模型，不是DJI/PX4 SITL，也不是妙算3实测。',
    '编制日期：2026-11-19　｜　修订日期：2026-11-20　｜　交付截止：2026-11-20 晚间']:
    text(doc.add_paragraph(),s)
doc.add_page_break()
markdown((ROOT/'results/conclusions.md').read_text())
doc.add_page_break()
markdown((ROOT/'docs/research_report.md').read_text())
doc.add_page_break()
overview,detail=(ROOT/'results/full_chain/summary.md').read_text().split('## 分场景',1)
markdown(overview)
doc.add_picture(str(ROOT/'results/full_chain/comparison.png'),width=Cm(17.8))
doc.add_page_break();markdown('## 分场景'+detail)
for heading,caption,path in [
 ('检测器统一复测图','DUT Anti-UAV 原始 train/val/test 划分；三种检测器均在同一RTX 4060工作站复测。','results/detection/comparison.png'),
 ('身份关联统一仿真图','几何、运动与多线索融合在相同随机试验上的身份准确率、接受率和切换次数。','results/association/comparison.png')]:
    candidate=ROOT/path
    if candidate.exists():
        doc.add_page_break();text(doc.add_paragraph(style='Heading 2'),heading)
        p=text(doc.add_paragraph(),caption);p.paragraph_format.keep_with_next=True
        doc.add_picture(str(candidate),width=Cm(17.8))
footer=sec.footer.paragraphs[0];footer.alignment=WD_ALIGN_PARAGRAPH.RIGHT
footer.add_run('第 ')
fld=OxmlElement('w:fldSimple');fld.set(qn('w:instr'),'PAGE');footer._p.append(fld)
footer.add_run(' 页')
out=ROOT/'output/word/uav_tracking_report.docx';out.parent.mkdir(parents=True,exist_ok=True)
doc.save(out)
print(out)

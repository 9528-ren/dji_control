"""Build the current deployment feasibility report from its Markdown source."""
import json
from pathlib import Path

from docx import Document
from docx.enum.table import WD_CELL_VERTICAL_ALIGNMENT
from docx.enum.text import WD_ALIGN_PARAGRAPH
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.shared import Cm, Pt

from pair_motion import SCENES

ROOT = Path(__file__).resolve().parents[1]
WORD = ROOT / "output/word"
MODELS = ("LETrack", "SGLATrack", "AVTrack")


def results_table():
    yield ("工况", "跟踪器", "RMSE/m", "平均 IoU", "P95/ms", "结果")
    for title, (scene, seed) in SCENES.items():
        for model in MODELS:
            path = ROOT / "results/full_chain/pair" / f"{model}_{scene}_n1_s{seed}" / "summary.json"
            stats = json.loads(path.read_text())
            yield (title, model, f'{stats["formation_rmse_m"]:.3f}', f'{stats["visible_iou_mean"]:.3f}',
                   f'{stats["latency_p95_ms"]:.2f}', "通过" if stats["follow_success"] else "未通过")


def add_table(doc, rows):
    rows = list(rows)
    table = doc.add_table(rows=0, cols=len(rows[0]))
    table.style = "Table Grid"
    widths = {4: (2.5, 3.9, 5.5, 5.9), 2: (4.2, 13.6), 3: (3.0, 7.7, 7.1), 6: (4.2, 3.2, 2.6, 2.6, 2.6, 2.6)}[len(rows[0])]
    table.autofit = False
    for column, width in zip(table.columns, widths):
        column.width = Cm(width)
    borders = OxmlElement("w:tblBorders")
    for key in ("top", "left", "bottom", "right", "insideH", "insideV"):
        edge = OxmlElement("w:"+key)
        for attr, value in (("val", "single"), ("sz", "4"), ("color", "D9D9D9")):
            edge.set(qn("w:"+attr), value)
        borders.append(edge)
    table._tbl.tblPr.append(borders)
    for index, values in enumerate(rows):
        row = table.add_row()
        row._tr.get_or_add_trPr().append(OxmlElement("w:cantSplit"))
        if index == 0:
            row._tr.get_or_add_trPr().append(OxmlElement("w:tblHeader"))
        for cell, value, width in zip(row.cells, values, widths):
            cell.width = Cm(width)
            cell.vertical_alignment = WD_CELL_VERTICAL_ALIGNMENT.CENTER
            paragraph = cell.paragraphs[0]
            if len(values) == 6 and width == 2.6:
                paragraph.alignment = WD_ALIGN_PARAGRAPH.CENTER
            paragraph.paragraph_format.space_after = Pt(3)
            paragraph.paragraph_format.space_before = Pt(3)
            paragraph.paragraph_format.line_spacing = 1.05
            run = paragraph.add_run(value)
            run.font.size = Pt(14)
            if index == 0:
                run.bold = True
                shade = OxmlElement("w:shd")
                shade.set(qn("w:fill"), "E7EDF4")
                cell._tc.get_or_add_tcPr().append(shade)


def main():
    doc = Document(WORD / "uav_tracking_report.docx")
    for name, size in (("Normal", 14), ("Title", 22), ("Heading 1", 22), ("Heading 2", 16), ("Footer", 14)):
        style = doc.styles[name]
        style.font.name = "宋体"
        style.font.size = Pt(size)
        style.font.no_proof = True
        fonts = style.element.get_or_add_rPr().rFonts
        for attr in list(fonts.attrib):
            if attr.lower().endswith("theme"):
                del fonts.attrib[attr]
        for script in ("eastAsia", "ascii", "hAnsi", "cs"):
            fonts.set(qn("w:" + script), "宋体")
    settings = doc.settings.element
    for name in ("hideSpellingErrors", "hideGrammaticalErrors"):
        element = OxmlElement("w:" + name)
        settings.insert_element_before(element, "w:proofState")
    for child in list(doc._body._body):
        if child.tag != qn("w:sectPr"):
            doc._body._body.remove(child)
    for block in (ROOT / "docs/single_follower_report.md").read_text().strip().split("\n\n"):
        if block == "{{page}}":
            continue
        elif block == "{{results}}":
            add_table(doc, results_table())
        elif block.startswith("|"):
            add_table(doc, (tuple(cell.strip() for cell in line.strip("|").split("|"))
                            for index, line in enumerate(block.splitlines()) if index != 1))
        elif block.startswith("### "):
            doc.add_heading(block[4:], level=2)
        elif block.startswith("## "):
            heading = doc.add_heading(block[3:], level=1)
            if block.startswith("## 一") or block.startswith("## 附录"):
                heading.paragraph_format.page_break_before = True
        elif block.startswith("# "):
            doc.add_paragraph(block[2:], style="Title")
        else:
            paragraph = doc.add_paragraph()
            for index, part in enumerate(block.split("**")):
                paragraph.add_run(part).bold = bool(index % 2)
            paragraph.paragraph_format.line_spacing = 1.05
            paragraph.paragraph_format.space_before = Pt(5)
    print(WORD / "single_follower_report.docx")
    doc.save(WORD / "single_follower_report.docx")


if __name__ == "__main__":
    main()

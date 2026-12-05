# -*- coding: utf-8 -*-
"""Render the assignment report from Markdown to DOCX.

The report is written in Markdown so that it is reviewable in the repository; this script
turns that source into a typeset Word document, which the LibreOffice Kit then exports to
PDF. Only the Markdown constructs used by the report are supported: headings, paragraphs,
bullet and numbered lists, pipe tables, fenced code blocks and horizontal rules.
"""

from __future__ import annotations

import re
import sys
from pathlib import Path

from docx import Document
from docx.enum.section import WD_SECTION
from docx.enum.table import WD_TABLE_ALIGNMENT
from docx.enum.text import WD_ALIGN_PARAGRAPH, WD_BREAK
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.shared import Cm, Pt, RGBColor

BODY_FONT = "Calibri"
CODE_FONT = "Consolas"
ACCENT = RGBColor(0x1F, 0x3A, 0x5F)
GREY = RGBColor(0x55, 0x55, 0x55)

INLINE = re.compile(r"(\*\*.+?\*\*|`[^`]+`|\[[^\]]+\]\([^)]+\))")
METADATA = re.compile(r"^\*\*[^*]+:\*\*")


def set_style(document):
    normal = document.styles["Normal"]
    normal.font.name = BODY_FONT
    normal.font.size = Pt(10.5)
    normal.element.rPr.rFonts.set(qn("w:eastAsia"), BODY_FONT)
    normal.paragraph_format.space_after = Pt(6)
    # Exact spacing: LibreOffice and Word disagree about how to scale `w:line` set as a
    # multiple, and the report is rendered by LibreOffice. 13pt for 10.5pt text is 1.24.
    normal.paragraph_format.line_spacing = Pt(13)

    for name, size, bold, italic in (
        ("Heading 1", 15, True, False),
        ("Heading 2", 12.5, True, False),
        ("Heading 3", 11, True, True),
    ):
        style = document.styles[name]
        style.font.name = BODY_FONT
        style.font.size = Pt(size)
        style.font.bold = bold
        style.font.italic = italic
        style.font.color.rgb = ACCENT
        style.paragraph_format.space_before = Pt(14 if name == "Heading 1" else 10)
        style.paragraph_format.space_after = Pt(6)
        style.paragraph_format.keep_with_next = True


def add_page_number(paragraph):
    run = paragraph.add_run()
    start = OxmlElement("w:fldChar")
    start.set(qn("w:fldCharType"), "begin")
    instr = OxmlElement("w:instrText")
    instr.set(qn("xml:space"), "preserve")
    instr.text = "PAGE"
    end = OxmlElement("w:fldChar")
    end.set(qn("w:fldCharType"), "end")
    run._r.append(start)
    run._r.append(instr)
    run._r.append(end)


def shade(cell, hex_fill):
    properties = cell._tc.get_or_add_tcPr()
    fill = OxmlElement("w:shd")
    fill.set(qn("w:val"), "clear")
    fill.set(qn("w:color"), "auto")
    fill.set(qn("w:fill"), hex_fill)
    properties.append(fill)


def add_inline(paragraph, text, bold=False, italic=False, size=None, color=None):
    for part in INLINE.split(text):
        if not part:
            continue
        if part.startswith("**") and part.endswith("**") and len(part) > 4:
            for chunk in re.split(r"(`[^`]+`)", part[2:-2]):
                if not chunk:
                    continue
                run = paragraph.add_run(chunk[1:-1] if chunk.startswith("`") else chunk)
                run.bold = True
                if chunk.startswith("`"):
                    run.font.name = CODE_FONT
                    run.font.size = Pt(9.5)
        elif part.startswith("`") and part.endswith("`") and len(part) > 2:
            run = paragraph.add_run(part[1:-1])
            run.font.name = CODE_FONT
            run.font.size = Pt(9.5)
        elif part.startswith("[") and "](" in part:
            label, url = part[1:-1].split("](", 1)
            run = paragraph.add_run(label)
            run.font.color.rgb = RGBColor(0x1D, 0x4E, 0x89)
            run.font.underline = True
            if url and not url.endswith(label):
                run = paragraph.add_run(f" ({url})")
                run.font.size = Pt(9)
                run.font.color.rgb = GREY
        else:
            run = paragraph.add_run(part)
            if bold:
                run.bold = True
        if italic:
            run.italic = True
        if size:
            run.font.size = Pt(size)
        if color:
            run.font.color.rgb = color


def add_table(document, rows):
    header, body = rows[0], rows[1:]
    table = document.add_table(rows=1, cols=len(header))
    table.style = "Table Grid"
    table.alignment = WD_TABLE_ALIGNMENT.CENTER
    table.autofit = False
    widths = [Cm(5.6), Cm(6.4), Cm(4.2)] if len(header) == 3 else [Cm(16.2 / len(header))] * len(header)
    for index, width in enumerate(widths):
        table.columns[index].width = width
    for index, label in enumerate(header):
        cell = table.rows[0].cells[index]
        cell.width = widths[index]
        cell.text = ""
        paragraph = cell.paragraphs[0]
        paragraph.paragraph_format.line_spacing = Pt(11)
        run = paragraph.add_run(label)
        run.bold = True
        run.font.size = Pt(9.5)
        shade(cell, "E8EDF4")
    for row in body:
        cells = table.add_row().cells
        for index, value in enumerate(row[: len(header)]):
            cells[index].width = widths[index]
            cells[index].text = ""
            paragraph = cells[index].paragraphs[0]
            paragraph.paragraph_format.line_spacing = Pt(11)
            add_inline(paragraph, value, size=9.5)
    for row in table.rows:
        properties = row._tr.get_or_add_trPr()
        cant_split = OxmlElement("w:cantSplit")
        properties.append(cant_split)
    document.add_paragraph()


def add_code(document, lines):
    paragraph = document.add_paragraph()
    paragraph.paragraph_format.space_before = Pt(4)
    paragraph.paragraph_format.space_after = Pt(8)
    paragraph.paragraph_format.left_indent = Cm(0.3)
    run = paragraph.add_run("\n".join(lines))
    run.font.name = CODE_FONT
    run.font.size = Pt(8.5)
    shading = OxmlElement("w:shd")
    shading.set(qn("w:val"), "clear")
    shading.set(qn("w:fill"), "F4F5F7")
    paragraph._p.get_or_add_pPr().append(shading)


def render(source: Path, output: Path):
    document = Document()
    set_style(document)

    section = document.sections[0]
    section.top_margin = Cm(2.2)
    section.bottom_margin = Cm(2.0)
    section.left_margin = Cm(2.4)
    section.right_margin = Cm(2.4)

    header = section.header.paragraphs[0]
    header.text = "Software Development Tools — Assignment 1"
    header.alignment = WD_ALIGN_PARAGRAPH.RIGHT
    for run in header.runs:
        run.font.size = Pt(8.5)
        run.font.color.rgb = GREY

    add_page_number(section.footer.paragraphs[0])
    section.footer.paragraphs[0].alignment = WD_ALIGN_PARAGRAPH.CENTER

    lines = source.read_text(encoding="utf-8").splitlines()
    index = 0
    first_heading = True
    while index < len(lines):
        line = lines[index]
        stripped = line.strip()

        if stripped.startswith("```"):
            index += 1
            block = []
            while index < len(lines) and not lines[index].strip().startswith("```"):
                block.append(lines[index])
                index += 1
            add_code(document, block)
            index += 1
            continue

        if not stripped:
            index += 1
            continue

        if stripped == "---":
            index += 1
            continue

        if stripped.startswith("# "):
            text = stripped[2:]
            if first_heading:
                paragraph = document.add_paragraph()
                paragraph.alignment = WD_ALIGN_PARAGRAPH.LEFT
                run = paragraph.add_run(text)
                run.bold = True
                run.font.size = Pt(20)
                run.font.color.rgb = ACCENT
                paragraph.paragraph_format.space_after = Pt(4)
                first_heading = False
            else:
                document.add_page_break()
                document.add_heading(text, level=1)
            index += 1
            continue

        if stripped.startswith("## "):
            document.add_heading(stripped[3:], level=2)
            index += 1
            continue

        if stripped.startswith("### "):
            document.add_heading(stripped[4:], level=3)
            index += 1
            continue

        if stripped.startswith("| "):
            rows = []
            while index < len(lines) and lines[index].strip().startswith("|"):
                raw = lines[index].strip().strip("|")
                cells = [cell.strip() for cell in raw.split("|")]
                if not all(re.fullmatch(r":?-{2,}:?", cell) for cell in cells):
                    rows.append(cells)
                index += 1
            if rows:
                add_table(document, rows)
            continue

        if stripped.startswith("- "):
            while index < len(lines) and lines[index].strip().startswith("- "):
                text = lines[index].strip()[2:]
                index += 1
                # A wrapped bullet continues on indented lines that are not a new item.
                while index < len(lines) and lines[index].startswith("  ") and lines[index].strip():
                    text = text + " " + lines[index].strip()
                    index += 1
                paragraph = document.add_paragraph(style="List Bullet")
                paragraph.paragraph_format.line_spacing = Pt(13)
                paragraph.paragraph_format.space_after = Pt(3)
                add_inline(paragraph, text)
            continue

        if re.match(r"^\d+\. ", stripped):
            while index < len(lines) and re.match(r"^\d+\. ", lines[index].strip()):
                text = re.sub(r"^\d+\. ", "", lines[index].strip())
                index += 1
                while index < len(lines) and lines[index].startswith("  ") and lines[index].strip():
                    text = text + " " + lines[index].strip()
                    index += 1
                paragraph = document.add_paragraph(style="List Number")
                paragraph.paragraph_format.line_spacing = Pt(13)
                paragraph.paragraph_format.space_after = Pt(3)
                add_inline(paragraph, text)
            continue

        # A paragraph is one or more consecutive plain lines; the Markdown source is
        # hard-wrapped for review, so the lines are joined before they become a paragraph.
        # A line that is entirely a bold label ("**Module:** ...") stands alone.
        buffer = [stripped]
        index += 1
        while index < len(lines) and not METADATA.match(buffer[-1]):
            following = lines[index].strip()
            if (
                not following
                or following.startswith(("#", "|", "- ", "```", "---"))
                or re.match(r"^\d+\. ", following)
                or METADATA.match(following)
            ):
                break
            buffer.append(following)
            index += 1

        paragraph = document.add_paragraph()
        paragraph.alignment = WD_ALIGN_PARAGRAPH.JUSTIFY
        paragraph.paragraph_format.line_spacing = Pt(13)
        paragraph.paragraph_format.space_after = Pt(6)
        add_inline(paragraph, " ".join(buffer))

    output.parent.mkdir(parents=True, exist_ok=True)
    document.save(str(output))
    print(f"wrote {output}")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        print("usage: render_report.py <report.md> <report.docx>", file=sys.stderr)
        raise SystemExit(2)
    render(Path(sys.argv[1]), Path(sys.argv[2]))

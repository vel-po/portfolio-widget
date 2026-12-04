"""Генерирует варианты разметки виджета под разные шрифты.

Android-виджет не умеет менять шрифт на лету, поэтому для каждого шрифта
своя копия разметки. Запуск: python3 tools/gen_layouts.py
"""
import pathlib

ROOT = pathlib.Path(__file__).resolve().parent.parent
OUT = ROOT / "app/src/main/res/layout"
FONTS = {
    "sans": "sans-serif",
    "light": "sans-serif-light",
    "condensed": "sans-serif-condensed",
    "serif": "serif",
    "mono": "monospace",
}

for name in ("widget_main", "widget_row"):
    template = (ROOT / "tools" / f"{name}.template.xml").read_text(encoding="utf-8")
    for key, family in FONTS.items():
        (OUT / f"{name}_{key}.xml").write_text(template.replace("@@FONT@@", family), encoding="utf-8")
print("ok")

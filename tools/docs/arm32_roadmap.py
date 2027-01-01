import re
import sys
import tempfile
from datetime import date, timedelta
from pathlib import Path

import resvg_py
import roadmapper.roadmap
from roadmapper.roadmap import Roadmap
from roadmapper.timeline import Timeline
from roadmapper.timelinemode import TimelineMode

OUT = Path(__file__).resolve().parents[2] / "docs" / "imagens"
FIRST_DAY = date(2024, 1, 1)
STEPS = 8
WIDTH = 1180
ZOOM = 2
FONT = "Arial"
INK = "#1f2933"

BLUE = ("#1d4ed8", "#dbeafe")
GREEN = ("#047857", "#d1fae5")
AMBER = ("#b45309", "#fef3c7")

STAGES = [
    {
        "file": "arm32-1-boot.png",
        "title": "Stage 1: the game opens in 32 bits",
        "subtitle": "Difficulty: low. No C# and no mods yet, build with -Pbl.csharp=false",
        "groups": [
            ("1.1 Build", BLUE, [
                [("Ignore the 32-bit .so in Git", 1, 2), ("Add armeabi-v7a to abiFilters", 3, 4)],
                [("Guard the ARM64-only sources", 2, 4)],
            ], ("libbunny.so links", 4)),
            ("1.2 Game files", GREEN, [
                [("Copy the armeabi-v7a libraries", 3, 4), ("Match them with the metadata", 5, 6)],
            ], None),
            ("1.3 Boot", AMBER, [
                [("Load Unity and IL2CPP", 5, 6), ("Resolve the il2cpp_* exports", 7, 8)],
                [("Place one ShadowHook test hook", 6, 8)],
            ], ("Title screen", 8)),
        ],
    },
    {
        "file": "arm32-2-bridge.png",
        "title": "Stage 2: C# talks to the game",
        "subtitle": "Difficulty: medium. Pointer sizes, calling convention and exceptions",
        "groups": [
            ("2.1 Mono", BLUE, [
                [("Fetch the android-arm runtime", 1, 2), ("One assets/dotnet per ABI", 3, 4)],
                [("Set the android-arm identifier", 2, 3)],
            ], ("Mono starts", 4)),
            ("2.2 Memory layout", GREEN, [
                [("Dump the 32-bit game", 1, 2), ("String, array and list offsets", 3, 5)],
                [("Pointer size in TypeMap.cs", 3, 4)],
            ], None),
            ("2.3 Calls", AMBER, [
                [("AAPCS32 rules in AbiPlan.cs", 4, 5), ("Call frame in DotnetCall.cpp", 6, 7)],
                [("Catch game exceptions (EHABI)", 6, 8)],
            ], ("ExampleMod loads", 8)),
        ],
    },
    {
        "file": "arm32-3-content.png",
        "title": "Stage 3: content, tests and release",
        "subtitle": "Difficulty: high. ARM32 assembly and reading the game's machine code",
        "groups": [
            ("3.1 Hooks", BLUE, [
                [("Write the ARM32 register frame", 1, 2), ("Port HookGate.S", 3, 5)],
            ], ("Hooks with gates", 5)),
            ("3.2 Game code", GREEN, [
                [("Find the hook stages again", 2, 5)],
                [("Rewrite the limit patches", 3, 5), ("Patch the tile save", 6, 7)],
            ], None),
            ("3.3 Release", AMBER, [
                [("Run the test suite on ARM32", 5, 6), ("Measure memory and fps", 7, 8)],
                [("AOT for android-arm", 6, 7), ("Package", 8, 8)],
            ], ("Ready for main", 8)),
        ],
    },
]


class StepTimeline(Timeline):
    def set_locale(self, locale):
        super().set_locale(locale)
        self.week_generic_text_format = "Step {}"
        self.year_generic_text_format = "Order of work, not dates"


def tune(painter):
    measure = painter.get_text_dimension
    painter.get_text_dimension = lambda text, font, size: (measure(text, font, size)[0], measure("Ag", font, size)[1] - 3)
    painter.group_box_width_percentage = 0.13
    painter.timeline_width_percentage = 0.87
    painter.right_margin = 75


def first_day(step):
    return (FIRST_DAY + timedelta(weeks=step - 1)).isoformat()


def last_day(step):
    return (FIRST_DAY + timedelta(weeks=step, days=-1)).isoformat()


def add_group(roadmap, name, colours, rows, milestone):
    dark, light = colours
    group = roadmap.add_group(name, font=FONT, font_size=14, font_colour="white", fill_colour=dark)
    for index, row in enumerate(rows):
        text, start, end = row[0]
        style = {"font": FONT, "font_size": 13, "font_colour": INK, "fill_colour": light}
        task = group.add_task(text, first_day(start), last_day(end), **style)
        for text, start, end in row[1:]:
            task.add_parallel_task(text, first_day(start), last_day(end), **style)
        if milestone and index == 0:
            text, step = milestone
            task.add_milestone(text, last_day(step), font=FONT, font_size=13, font_colour=dark, fill_colour=dark)


def draw(stage, folder):
    roadmap = Roadmap(WIDTH, 900, colour_theme="DEFAULT", show_marker=False, painter_type="svg")
    tune(roadmap._painter)
    roadmap.set_background_colour("white")
    roadmap.set_title(stage["title"], font=FONT, font_size=24, font_colour=INK)
    roadmap.set_subtitle(stage["subtitle"], font=FONT, font_size=14, font_colour="#52606d")
    roadmap.set_timeline(
        TimelineMode.WEEKLY, start=FIRST_DAY.isoformat(), number_of_items=STEPS, show_generic_dates=True,
        year_font=FONT, year_font_size=13, year_font_colour="white", year_fill_colour="#323f4b",
        item_font=FONT, item_font_size=13, item_font_colour=INK, item_fill_colour="#e4e7eb",
    )
    for group in stage["groups"]:
        add_group(roadmap, *group)
    roadmap.set_footer("Bunny Loader, docs/ARM32.md. Drawn with github.com/csgoh/roadmapper", font=FONT, font_size=12, font_colour="#7b8794")
    roadmap.draw()
    svg = Path(folder) / "stage.svg"
    roadmap.save(str(svg))
    text = re.sub(r'(<text[^>]*?)\bstroke="', r'\1fill="', svg.read_text(encoding="utf-8"))
    (OUT / stage["file"]).write_bytes(bytes(resvg_py.svg_to_bytes(svg_string=text, zoom=ZOOM)))


def main():
    roadmapper.roadmap.Timeline = StepTimeline
    with tempfile.TemporaryDirectory() as folder:
        for stage in STAGES:
            draw(stage, folder)


if __name__ == "__main__":
    sys.exit(main())

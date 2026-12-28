#!/usr/bin/env python3
"""Prepares the launcher's background scenery.

Usage: python tools/scenery.py <folder of an unpacked pack>...

The art is by CraftPix, four free packs listed in THIRD_PARTY_NOTICES.md. Their
license does not let the files be handed on by themselves, so they stay out of
Git: the output goes to local/launcher-assets/scenery/, which the build packs
into the app. Without it the launcher keeps its plain gradient. Each pack is
recognized by its folders, so one can be prepared again without the others.

Each scene is a folder with its layers from far (0.png, the sky) to near,
576x324 and seamless from side to side. The order has to match the
Scene enum in Scenery.kt.
"""
import os
import shutil
import sys
from collections import Counter

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "local", "launcher-assets", "scenery")
SIZE = (576, 324)

# folder in the pack, then its layers: "a+b" are drawn together, at one speed,
# and "a*" is only the crystals of "a", which keep their light at night
SCENES = {
    # Free Nature Backgrounds Pixel Art
    "tree": ("nature_1", ["1", "2", "3", "10+5+6", "7+8"]),
    "plains": ("nature_2", ["1", "2", "3", "4"]),
    "mountain": ("nature_3", ["1", "2", "3", "4"]),
    "woods": ("nature_4", ["1", "2", "3", "4"]),
    "field": ("nature_5", ["1", "2", "5", "3", "4"]),
    "rocks": ("nature_7", ["1", "2"]),
    "coast": ("nature_8", ["1"]),
    "aurora": ("nature_6", ["2", "1", "3"]),
    # Free Mountain Backgrounds Pixel Art
    "hills": ("m1", ["1", "2", "3", "4", "5"]),
    "ember": ("m2", ["1", "2", "3", "4", "5", "6+7"]),
    "ice": ("m3", ["1", "3", "2", "4", "5"]),
    "terraces": ("m4", ["1", "2", "3"]),
    "valley": ("m5", ["2", "3", "4", "5"]),
    "snow": ("m6", ["1", "2", "3", "4", "5"]),
    "falls": ("m7", ["1", "2+3_3"]),
    "crags": ("m8", ["1_1", "2", "3"]),
    # Free Pixel Art Cloud and Sky Backgrounds
    "sunset": ("1. NEW CLOUDS", ["1", "2", "3"]),
    "teal": ("2. NEW CLOUDS", ["1", "2"]),
    "moonlit": ("3. NEW CLOUDS", ["1", "2", "3", "4+5", "6"]),
    "clouds": ("4. NEW CLOUDS", ["1", "2", "3"]),
    # Free Crystal Cave Pixel Art Backgrounds
    "burrow": ("PNG/background 1", ["Plan 5", "Plan 4", "Plan 3", "Plan 2", "Plan 2*", "Plan 1"]),
    "cascade": ("PNG/background 2", ["Plan 4", "Plan 3", "Plan 3*", "Plan 2", "Plan 2*", "Plan 1"]),
    "blossom": ("PNG/background 3", ["Plan 4", "Plan 4*", "Plan 3", "Plan 3*", "Plan 2", "Plan 2*", "Plan 1"]),
    "grotto": ("PNG/background 4", ["Plan 5", "Plan 4", "Plan 3", "Plan 2", "Plan 2*", "Plan 1"]),
}

# skies painted on the same layer as the clouds, the sea or the cave: these
# colors, down to that row, become a layer of their own, so that stars and moon
# fit behind the rest
SKIES = {
    "mountain": ("76b9e3", SIZE[1]),
    "rocks": ("71bae7", SIZE[1]),
    "coast": ("d8eff5", 78),
    "ice": ("61d8ff", SIZE[1]),
    "terraces": ("86bfff", SIZE[1]),
    "falls": ("6eaacc", SIZE[1]),
    "crags": ("bfb8ce b4a0b9 ab99b1 9e8ca6", SIZE[1]),
    "burrow": ("d2dded b2c3dc", SIZE[1]),
}

# a second moon, too small to be the real one of Scenery.kt
MOONS = {"ember": "f7d9e1"}

# strokes left behind by the painter: scene, layer, first clean row
SPECKS = {("ice", "3"): 40}

# the crystals, and the blossoming tree
CRYSTALS = """
    eec6d3 dca8b9 9b7a85 84646f bc99a5 c5d4ff 9ebaff 7ba3fd 6785df 5578cd 4961b4 3141a3 778aca d7c0e6 dfd9ff
    cbc4fb b8b2d4 b09cd7 aaa6c8 c7c2e6 d0f3cb b7e5b0 a9c8a4 8eab89 7b9776
    b1c4d3 97b0c4 7a9ab4 597f9d 4b6b84 d1d2e3 b3b5d1 9597bf 6d70a7 585b91 e5dae8 d3c1d9 c2a8ca ac88b7 9b71a9
    d8e8d4 bfdab9 a5cb9d 84b878 6caa5e
    a789ac d3c2d6 f1dbe7 f4e3ec e9c6d9 e6bdd3 edd0e0 d48eb4 d591b6 dca3c2 e0aec9 cc7aa6 673e6d
    fce5f1 fa9ace c478a1 a25d82 6c3854 f3e0ea ebcbdc da9dbe d289b0 e3b7cf
    e3effe afc5e2 a3bddf 99afcc 728caf
"""


def colors(text):
    return {tuple(bytes.fromhex(name)) for name in text.split()}


def keep(image, wanted):
    """Only the pixels [wanted] accepts; the rest becomes transparent."""
    out = image.copy()
    pixels = out.load()
    for y in range(out.height):
        for x in range(out.width):
            if not wanted(pixels[x, y][:3], y):
                pixels[x, y] = (0, 0, 0, 0)
    return out


def full_sky(image, sky, rows):
    """The sky as if nothing were in front of it: each row goes on with its own colors."""
    out = image.copy()
    pixels = out.load()
    fills = []
    for y in range(out.height):
        # every fourth pixel by itself, so that dithering stays dithering
        seen = [Counter() for _ in range(4)]
        for x in range(out.width):
            if y < rows and pixels[x, y][:3] in sky:
                seen[x % 4][pixels[x, y][:3]] += 1
        fills.append([count.most_common(1)[0][0] for count in seen] if all(seen) else None)
    first = next(fill for fill in fills if fill)
    for y in range(out.height):
        fills[y] = fills[y] or (fills[y - 1] if y else first)
        for x in range(out.width):
            if y >= rows or pixels[x, y][:3] not in sky:
                pixels[x, y] = fills[y][x % 4] + (255,)
    return out


def load(path):
    image = Image.open(path).convert("RGBA")
    if image.size != SIZE:
        sys.exit("%s is %dx%d" % ((path,) + image.size))
    # some layers were saved a hair short of solid
    image.putalpha(image.getchannel("A").point(lambda alpha: 255 if alpha >= 250 else alpha))
    return image


def prepare(name, folder, layers):
    images = []
    for layer in layers:
        image = Image.new("RGBA", SIZE)
        for part in layer.rstrip("*").split("+"):
            piece = load(os.path.join(folder, part + ".png"))
            clean = SPECKS.get((name, part), 0)
            image.alpha_composite(keep(piece, lambda _, y: y >= clean) if clean else piece)
        if layer.endswith("*"):
            crystals = colors(CRYSTALS)
            image = keep(image, lambda color, _: color in crystals)
        images.append(image)
    if name in SKIES:
        sky, rows = colors(SKIES[name][0]), SKIES[name][1]
        images[0:1] = [
            full_sky(images[0], sky, rows),
            keep(images[0], lambda color, y: y >= rows or color not in sky),
        ]
    if name in MOONS:
        images[0] = full_sky(images[0], {c for _, c in images[0].convert("RGB").getcolors()} - colors(MOONS[name]), SIZE[1])
    return images


def main():
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    for pack in sys.argv[1:]:
        found = {name: scene for name, scene in SCENES.items() if os.path.isdir(os.path.join(pack, scene[0]))}
        if not found:
            sys.exit("no known scene in " + pack)
        for name, (folder, layers) in found.items():
            images = prepare(name, os.path.join(pack, folder), layers)
            target = os.path.join(OUT, name)
            shutil.rmtree(target, ignore_errors=True)
            os.makedirs(target)
            for index, image in enumerate(images):
                image.save(os.path.join(target, "%d.png" % index), optimize=True)
            print(name, len(images), "layers")


if __name__ == "__main__":
    main()

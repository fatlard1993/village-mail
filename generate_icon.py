#!/usr/bin/env python3
"""Generate Village Mail's mod menu icon: the mod's own mailbox, drawn the way
a Minecraft inventory block is, stood on grass under a clear sky, its little
red flag raised, a letter sticking out of its slot with a red seal on it, and
another sealed letter flying in from the upper right. A mailbox with mail.

The mailbox is the mod's block model (models/block/mailbox.json) and its own
textures, every element ray-cast in a parallel projection at four icon pixels
to a texel, so each face is its texture at whole-number scale, sheared to the
view and never smoothed. It is turned so its slotted front faces down-right
and its flag side down-left; the flag is lifted to stand above the lid, the
cue for mail waiting. The letters are plain paper with a wax seal in the
mailbox's own flag red; the flying one is a flat sprite at three pixels to a
texel, a dropped-item size beside the block. A dark rim holds the mailbox's
blue against the sky when the mod menu draws it at 32px.

Pure stdlib PNG reader and writer (zlib + struct) so it runs without Pillow,
the same script generated art approach as the rest of the suite.
Deterministic: re-running produces identical bytes. Vanilla pixels (the grass)
are read straight out of the Minecraft jar.

Usage: python3 generate_icon.py [path/to/minecraft.jar]
"""

import glob
import json
import os
import struct
import sys
import zipfile
import zlib

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "src/main/resources/assets/village-mail/icon.png")

_JAR = None


def minecraft_version():
    """The version this mod targets, so the icon is cut from the same jar the
    mod is built against rather than whatever happens to be cached."""
    path = os.path.join(HERE, "gradle.properties")
    if not os.path.exists(path):
        return None
    for line in open(path):
        key, sep, value = line.partition("=")
        if sep and key.strip() == "minecraft_version":
            return value.strip()
    return None


def find_jar():
    """Loom caches the remapped Minecraft jars after a build; that is where the
    vanilla art comes from. Override with an argument or $MINECRAFT_JAR."""
    global _JAR
    if _JAR:
        return _JAR
    if len(sys.argv) > 1:
        _JAR = sys.argv[1]
        return _JAR
    if os.environ.get("MINECRAFT_JAR"):
        _JAR = os.environ["MINECRAFT_JAR"]
        return _JAR
    cache = os.path.expanduser("~/.gradle/caches/fabric-loom")
    names = ("minecraft-merged.jar", "minecraft-client.jar")
    found = []
    version = minecraft_version()
    if version:
        for name in names:
            found += glob.glob(os.path.join(cache, version, name))
    if not found:
        for name in names:
            found += glob.glob(os.path.join(cache, "*", name))
    if not found:
        sys.exit("no cached Minecraft jar found: build the mod once, "
                 "or pass a jar path as the first argument")
    _JAR = max(found, key=os.path.getmtime)
    return _JAR


def vanilla(name):
    """Read assets/minecraft/textures/<name> out of the vanilla jar."""
    with zipfile.ZipFile(find_jar()) as jar:
        return decode_png(jar.read("assets/minecraft/textures/" + name))


def decode_png(data):
    """Minimal PNG reader: no interlacing, every colour type and bit depth
    vanilla actually ships. Returns rows of RGBA tuples."""
    pos = 8
    idat = b""
    width = height = depth = ctype = None
    palette = trns = None
    while pos < len(data):
        (length,) = struct.unpack(">I", data[pos:pos + 4])
        tag = data[pos + 4:pos + 8]
        body = data[pos + 8:pos + 8 + length]
        pos += 12 + length
        if tag == b"IHDR":
            width, height, depth, ctype, _, _, interlace = struct.unpack(">IIBBBBB", body)
            assert interlace == 0, "interlaced PNG not supported"
        elif tag == b"PLTE":
            palette = body
        elif tag == b"tRNS":
            trns = body
        elif tag == b"IDAT":
            idat += body
        elif tag == b"IEND":
            break

    channels = {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}[ctype]
    stride = (width * channels * depth + 7) // 8
    step = max(1, (channels * depth) // 8)
    raw = zlib.decompress(idat)
    out = bytearray(stride * height)
    prev = bytearray(stride)
    p = 0
    for y in range(height):
        filt = raw[p]
        p += 1
        line = bytearray(raw[p:p + stride])
        p += stride
        if filt == 1:
            for i in range(step, stride):
                line[i] = (line[i] + line[i - step]) & 0xFF
        elif filt == 2:
            for i in range(stride):
                line[i] = (line[i] + prev[i]) & 0xFF
        elif filt == 3:
            for i in range(stride):
                a = line[i - step] if i >= step else 0
                line[i] = (line[i] + ((a + prev[i]) >> 1)) & 0xFF
        elif filt == 4:
            for i in range(stride):
                a = line[i - step] if i >= step else 0
                b = prev[i]
                c = prev[i - step] if i >= step else 0
                pa, pb, pc = abs(b - c), abs(a - c), abs(a + b - 2 * c)
                pr = a if (pa <= pb and pa <= pc) else (b if pb <= pc else c)
                line[i] = (line[i] + pr) & 0xFF
        out[y * stride:(y + 1) * stride] = line
        prev = line

    pixels = []
    if depth < 8:
        per = 8 // depth
        mask = (1 << depth) - 1
        for y in range(height):
            base = y * stride
            row = []
            for x in range(width):
                i = x * channels
                value = (out[base + i // per] >> (8 - depth * (i % per + 1))) & mask
                if ctype == 3:
                    r, g, b = palette[value * 3:value * 3 + 3]
                    a = trns[value] if trns and value < len(trns) else 255
                    row.append((r, g, b, a))
                else:
                    v = value * 255 // mask
                    row.append((v, v, v, 255))
            pixels.append(row)
        return pixels

    for y in range(height):
        base = y * stride
        row = []
        for x in range(width):
            i = base + x * channels
            if ctype == 6:
                row.append(tuple(out[i:i + 4]))
            elif ctype == 2:
                row.append((out[i], out[i + 1], out[i + 2], 255))
            elif ctype == 4:
                row.append((out[i], out[i], out[i], out[i + 1]))
            elif ctype == 0:
                row.append((out[i], out[i], out[i], 255))
            else:
                r, g, b = palette[out[i] * 3:out[i] * 3 + 3]
                a = trns[out[i]] if trns and out[i] < len(trns) else 255
                row.append((r, g, b, a))
        pixels.append(row)
    return pixels


def write_png(path, pixels):
    """pixels: rows of RGBA tuples."""
    height = len(pixels)
    width = len(pixels[0])
    raw = b"".join(b"\x00" + b"".join(bytes(px) for px in row) for row in pixels)

    def chunk(tag, body):
        c = tag + body
        return struct.pack(">I", len(body)) + c + struct.pack(">I", zlib.crc32(c))

    ihdr = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    png = (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr)
           + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(png)
    print("wrote %s (%dx%d)" % (path, width, height))


def mod_texture(name):
    """Read one of the mod's own textures."""
    path = os.path.join(HERE, "src/main/resources/assets/village-mail/textures", name)
    with open(path, "rb") as f:
        return decode_png(f.read())


def shade(px, factor):
    return (min(255, int(px[0] * factor)), min(255, int(px[1] * factor)),
            min(255, int(px[2] * factor)), px[3])


def tint(px, colour):
    return (px[0] * colour[0] // 255, px[1] * colour[1] // 255,
            px[2] * colour[2] // 255, px[3])


SIZE = 128
SKY = (0x8E, 0xB4, 0xEC, 0xFF)
RIM = (0x1C, 0x1E, 0x26, 0xFF)
GRASS_TINT = (0x91, 0xBD, 0x59)
LIGHT_TOP, LIGHT_RIGHT, LIGHT_LEFT, LIGHT_UNDER = 1.0, 0.9, 0.68, 0.5

TOWARD_VIEWER = (1.0, 1.0, 1.0)
IDENTITY = ((1, 0, 0), (0, 1, 0), (0, 0, 1))


def apply(m, v):
    return tuple(m[i][0] * v[0] + m[i][1] * v[1] + m[i][2] * v[2] for i in range(3))


def transpose(m):
    return tuple(tuple(m[j][i] for j in range(3)) for i in range(3))


class Cube:
    """A box in its own frame (lo..hi), placed in the scene by a rotation m
    and a translation t: scene = m * local + t. sample(axis, sign, f) gives
    the colour of the face the ray leaves by, f the hit point as a fraction
    across the box on each axis."""

    def __init__(self, lo, hi, sample, m=IDENTITY, t=(0, 0, 0), group="thing"):
        self.lo, self.hi, self.sample = lo, hi, sample
        self.m, self.t, self.group = m, t, group
        self.mt = transpose(m)
        self.d = apply(self.mt, TOWARD_VIEWER)

    def hit(self, p0):
        o = apply(self.mt, tuple(p0[i] - self.t[i] for i in range(3)))
        near, far, face = -1e9, 1e9, None
        for i in range(3):
            if abs(self.d[i]) < 1e-9:
                if not self.lo[i] <= o[i] < self.hi[i]:
                    return None
                continue
            ta = (self.lo[i] - o[i]) / self.d[i]
            tb = (self.hi[i] - o[i]) / self.d[i]
            lo_t, hi_t = min(ta, tb), max(ta, tb)
            near = max(near, lo_t)
            if hi_t < far:
                far, face = hi_t, (i, 1 if self.d[i] > 0 else -1)
        if near >= far - 1e-9 or face is None:
            return None
        h = [o[i] + far * self.d[i] for i in range(3)]
        f = [min(0.999999, max(0.0, (h[i] - self.lo[i]) / (self.hi[i] - self.lo[i])))
             for i in range(3)]
        colour = self.sample(face[0], face[1], f)
        if colour is None or not colour[3]:
            return None
        n = [0, 0, 0]
        n[face[0]] = face[1]
        n = apply(self.m, n)
        light = (n[1] ** 2 * (LIGHT_TOP if n[1] > 0 else LIGHT_UNDER)
                 + n[0] ** 2 * LIGHT_RIGHT + n[2] ** 2 * LIGHT_LEFT)
        return far + sum(self.t), shade(colour, light), self.group


class Scene:
    """Parallel projection the way a Minecraft inventory block is drawn: x
    runs down to the right, z down to the left, y up; k icon pixels to a
    texel across, so every axis-aligned face is its texture at whole-number
    scale, sheared to the view and never smoothed."""

    def __init__(self, ox, oy, k):
        self.ox, self.oy, self.k = ox, oy, k
        self.cubes = []

    def add(self, cube):
        self.cubes.append(cube)

    def render(self, rim_groups=("thing",)):
        px = [[SKY] * SIZE for _ in range(SIZE)]
        owner = [[None] * SIZE for _ in range(SIZE)]
        for sy in range(SIZE):
            for sx in range(SIZE):
                X = (sx - self.ox + 0.5) / self.k
                Y = (sy - self.oy + 0.5) / self.k
                p0 = (Y + X / 2, 0.0, Y - X / 2)
                best = None
                for cube in self.cubes:
                    h = cube.hit(p0)
                    if h and (best is None or h[0] > best[0]):
                        best = h
                if best:
                    px[sy][sx] = best[1]
                    owner[sy][sx] = best[2]
        out = [row[:] for row in px]
        for y in range(SIZE):
            for x in range(SIZE):
                if owner[y][x] in rim_groups:
                    continue
                if any(0 <= y + dy < SIZE and 0 <= x + dx < SIZE
                       and owner[y + dy][x + dx] in rim_groups
                       for dy, dx in ((-1, 0), (1, 0), (0, -1), (0, 1))):
                    out[y][x] = RIM
        return out


def texel(tex, u, v):
    return tex[int(v) % len(tex)][int(u) % len(tex[0])]


# ---- block model elements (y up, north is -z), as in models/block/*.json

def element_sampler(faces):
    """faces: {"north": (tex, (u0, v0, u1, v1)), ...} as a block model gives
    them; missing faces are not drawn."""
    names = {(2, -1): "north", (2, 1): "south", (0, 1): "east", (0, -1): "west",
             (1, 1): "up", (1, -1): "down"}

    def sample(axis, sign, f):
        name = names[(axis, sign)]
        if name not in faces:
            return None
        tex, (u0, v0, u1, v1) = faces[name]
        fx, fy, fz = f
        if name == "north":
            fu, fv = 1 - fx, 1 - fy
        elif name == "south":
            fu, fv = fx, 1 - fy
        elif name == "east":
            fu, fv = 1 - fz, 1 - fy
        elif name == "west":
            fu, fv = fz, 1 - fy
        elif name == "up":
            fu, fv = fx, fz
        else:
            fu, fv = fx, 1 - fz
        return texel(tex, u0 + fu * (u1 - u0), v0 + fv * (v1 - v0))
    return sample


def block_model(scene, model, textures, m, t, group="thing"):
    """Every element of a block model json, placed by m and t."""
    for el in model["elements"]:
        faces = {}
        for name, face in el["faces"].items():
            faces[name] = (textures[face["texture"].lstrip("#")], face["uv"])
        scene.add(Cube(tuple(el["from"]), tuple(el["to"]), element_sampler(faces), m, t, group))




BLOCK_TO_SCENE = ((0, 0, -1), (0, 1, 0), (1, 0, 0))     # front (north) faces +x


def ground(scene, x0, z0, w, d, depth, grass_top, grass_side, dirt):
    """A grass block slab with its top at y 0, tiled 16 to a block."""
    lo, hi = (x0, -depth, z0), (x0 + w, 0, z0 + d)

    def sample(axis, sign, f):
        x, y, z = (lo[i] + f[i] * (hi[i] - lo[i]) for i in range(3))
        if axis == 1:
            return texel(grass_top, x, z)
        u = (x if axis == 2 else -z)
        v = -y
        return texel(grass_side if v < 16 else dirt, u, v)
    scene.add(Cube(lo, hi, sample, group="ground"))


PAPER = (0xF2, 0xEE, 0xE2, 0xFF)
PAPER_SHADE = (0xC8, 0xC2, 0xB2, 0xFF)
SEAL = (0xC8, 0x32, 0x32, 0xFF)       # the mailbox's own flag red
SEAL_DARK = (0x8C, 0x1E, 0x1E, 0xFF)


def letter_in_slot(scene, x0, x1, y0, z0, z1):
    """An envelope pushed into the slot, its sealed end sticking out."""
    lo, hi = (x0, y0, z0), (x1, y0 + 1, z1)
    w, d = x1 - x0, z1 - z0

    def sample(axis, sign, f):
        if axis != 1:
            return PAPER_SHADE
        i, j = int(f[0] * w), int(f[2] * d)   # i along x (out of the slot), j along z
        cx, cz = w - 3, d // 2
        if (i, j) in ((cx, cz - 1), (cx, cz), (cx + 1, cz - 1), (cx + 1, cz)):
            return SEAL if (i, j) != (cx + 1, cz) else SEAL_DARK
        return PAPER
    scene.add(Cube(lo, hi, sample))


ENVELOPE = [
    "bbbbbbbbbbbb",
    "bawaaaaaawab",
    "baawaaaawaab",
    "baaawaawaaab",
    "baaaarraaaab",
    "baaaarRaaaab",
    "baaaaaaaaaab",
    "bbbbbbbbbbbb",
]


def envelope_sprite():
    pal = {"a": PAPER, "b": PAPER_SHADE, "w": PAPER_SHADE, "r": SEAL, "R": SEAL_DARK}
    return [[pal[c] for c in row] for row in ENVELOPE]


def paste(px, sprite, left, top, k, rim=True):
    h, w = len(sprite) * k, len(sprite[0]) * k
    if rim:
        for y in range(top - 1, top + h + 1):
            for x in range(left - 1, left + w + 1):
                if 0 <= x < SIZE and 0 <= y < SIZE:
                    px[y][x] = RIM
    for y in range(h):
        for x in range(w):
            if 0 <= left + x < SIZE and 0 <= top + y < SIZE:
                c = sprite[y // k][x // k]
                if c[3]:
                    px[top + y][left + x] = c


def mailbox(scene, flag_lift, letter):
    """The mod's mailbox block model, front toward +x and its flag on the left
    face, the flag raised flag_lift texels, an envelope sticking letter texels
    out of its slot."""
    with open(os.path.join(HERE, "src/main/resources/assets/village-mail/models/block/mailbox.json")) as f:
        model = json.load(f)
    tex = {k: mod_texture("block/mailbox_%s.png" % k) for k in ("top", "bottom", "side", "front")}
    for el in model["elements"]:
        if el["name"] == "Flag":
            el["from"][1] += flag_lift
            el["to"][1] += flag_lift
    block_model(scene, model, tex, BLOCK_TO_SCENE, (16, 0, 0))
    # the slot is front texture columns 4-12, rows 2-4: scene z 3..12, y 11..14,
    # and the front face sits at scene x 13
    letter_in_slot(scene, 9, 13 + letter, 12, 4, 11)


def grass_textures():
    """Vanilla grass, tinted the plains green the game gives it. The top is
    pulled halfway to its own mean colour so the ground stays a quiet field
    behind the mailbox instead of speckle."""
    top = [[tint(p, GRASS_TINT) for p in row] for row in vanilla("block/grass_block_top.png")]
    mean = [sum(p[i] for row in top for p in row) // 256 for i in range(3)]
    top = [[tuple((p[i] + mean[i]) // 2 for i in range(3)) + (255,) for p in row] for row in top]
    side = vanilla("block/grass_block_side.png")
    overlay = vanilla("block/grass_block_side_overlay.png")
    side = [[tint(o, GRASS_TINT) if o[3] else p for p, o in zip(rp, ro)]
            for rp, ro in zip(side, overlay)]
    return top, side, vanilla("block/dirt.png")


def build_icon():
    top, side, dirt = grass_textures()
    scene = Scene(56, 86, 4)
    ground(scene, -6, -6, 30, 30, 40, top, side, dirt)
    mailbox(scene, flag_lift=5, letter=7)
    px = scene.render()
    paste(px, envelope_sprite(), 82, 10, 3)
    return px


if __name__ == "__main__":
    write_png(OUT, build_icon())

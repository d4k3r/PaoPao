"""Access to the original Windows game without running it.

PAOPAO.EXE ("Kawai Lianliankan 2", CHEN PROGRAM STUDY, 2002) is a Visual Basic 5
program compiled to native x86 code and packed with ASPack. `unpack` emulates just the
ASPack stub to get the plain image back; `Routines` then calls single functions of that
image (tile shifts, path search, move check) in the emulator. No Windows, no VB runtime
and no game window are involved: the few runtime helpers the functions need are
re-implemented below.
"""

import hashlib
import math
import random
import struct

import pefile
from unicorn import UC_ARCH_X86, UC_HOOK_CODE, UC_MODE_32, Uc
from unicorn.x86_const import (
    UC_X86_REG_EAX, UC_X86_REG_EIP, UC_X86_REG_ESP, UC_X86_REG_FP0, UC_X86_REG_FPCW,
    UC_X86_REG_FPSW, UC_X86_REG_FPTAG,
)

KNOWN_SHA256 = "9853a9bad906603e87b3321191fa42a40d6509a4f1280db5c5c2f6ab9f6909e8"
IMAGE_BASE = 0x400000

_API = 0x70000000       # every imported function gets a fake address in this page
_STACK = 0x10000000
_HEAP = 0x20000000
_RETURN = 0x50000000


class Image:
    """The unpacked program: raw memory image plus a map of fake API addresses."""

    def __init__(self, memory, imports):
        self.memory = memory
        self.imports = imports

    def u32(self, address):
        return struct.unpack_from("<I", self.memory, address - IMAGE_BASE)[0]


def is_known_build(path):
    with open(path, "rb") as f:
        return hashlib.sha256(f.read()).hexdigest() == KNOWN_SHA256


def unpack(path):
    pe = pefile.PE(path)
    raw = pe.__data__[:]
    size = _align(pe.OPTIONAL_HEADER.SizeOfImage)
    text = pe.sections[0]
    text_start = IMAGE_BASE + text.VirtualAddress
    text_end = text_start + text.Misc_VirtualSize - 1

    cpu = Uc(UC_ARCH_X86, UC_MODE_32)
    cpu.mem_map(IMAGE_BASE, size)
    cpu.mem_write(IMAGE_BASE, raw[:pe.OPTIONAL_HEADER.SizeOfHeaders])
    for section in pe.sections:
        data = raw[section.PointerToRawData:section.PointerToRawData + section.SizeOfRawData]
        if data:
            cpu.mem_write(IMAGE_BASE + section.VirtualAddress, data)
    cpu.mem_map(_STACK, 0x100000)
    cpu.mem_map(_HEAP, 0x1000000)
    cpu.mem_map(_API, 0x10000)
    cpu.reg_write(UC_X86_REG_ESP, _STACK + 0x80000)

    addresses, modules, state = {}, {}, {"heap": _HEAP, "entry": None}

    def fake_address(name):
        return addresses.setdefault(name, _API + 0x10 * (len(addresses) + 1))

    for library in pe.DIRECTORY_ENTRY_IMPORT:
        for entry in library.imports:
            cpu.mem_write(entry.address, struct.pack("<I", fake_address(entry.name.decode())))

    def on_api(_cpu, address, _size, _data):
        name = next(n for n, a in addresses.items() if a == address)
        if name in ("GetModuleHandleA", "LoadLibraryA"):
            module = _cstring(cpu, _argument(cpu, 0)).lower()
            _return(cpu, 1, modules.setdefault(module, 0x60000000 + 0x100000 * len(modules)))
        elif name == "GetProcAddress":
            handle, symbol = _argument(cpu, 0), _argument(cpu, 1)
            module = next(m for m, h in modules.items() if h == handle)
            symbol = "#%d" % symbol if symbol < 0x10000 else _cstring(cpu, symbol)
            _return(cpu, 2, fake_address("%s!%s" % (module, symbol)))
        elif name.endswith("!VirtualAlloc"):
            block = state["heap"]
            state["heap"] += _align(_argument(cpu, 1))
            _return(cpu, 4, block)
        elif name.endswith("!VirtualFree"):
            _return(cpu, 3, 1)
        else:
            raise RuntimeError("the unpacker called " + name)

    def on_text(_cpu, address, _size, _data):
        # The stub calls a dummy RET here once; the real entry comes after the VB imports.
        if any(n.startswith("msvbvm") for n in addresses):
            state["entry"] = address
            cpu.emu_stop()

    cpu.hook_add(UC_HOOK_CODE, on_api, begin=_API, end=_API + 0xFFFF)
    cpu.hook_add(UC_HOOK_CODE, on_text, begin=text_start, end=text_end)
    cpu.emu_start(IMAGE_BASE + pe.OPTIONAL_HEADER.AddressOfEntryPoint, 0)
    if state["entry"] is None:
        raise RuntimeError("the unpacker never reached the program entry point")

    imports = {a: n.split("!")[-1] for n, a in addresses.items()}
    return Image(bytes(cpu.mem_read(IMAGE_BASE, size)), imports)


def custom_resources(path, image):
    """{id: bytes} of the CUSTOM resources: the six sound effects."""
    found = {}
    for kind in pefile.PE(path).DIRECTORY_ENTRY_RESOURCE.entries:
        if str(kind.name) == "CUSTOM":
            for entry in kind.directory.entries:
                data = entry.directory.entries[0].data.struct
                found[entry.id] = image.memory[data.OffsetToData:data.OffsetToData + data.Size]
    return found


def pictures(image):
    """Raw bytes of every picture stored in the VB forms ("lt\\0\\0", size, data)."""
    position = 0
    while (position := image.memory.find(b"lt\0\0", position)) >= 0:
        size = struct.unpack_from("<I", image.memory, position + 4)[0]
        if size < len(image.memory):
            yield image.memory[position + 8:position + 8 + size]
        position += 8


class Routines:
    """Calls the original game logic. Boards are 11 rows of 18 ints, 0 meaning empty."""

    WIDTH, HEIGHT = 18, 11

    _BOARD_POINTER = 0x4B6044
    _ROUTE_SEGMENTS, _ROUTE_POINTS = 0x4B60B0, 0x4B60B4
    _SHIFTS = {1: 0x4A94B0, 2: 0x4A9710, 3: 0x4A9980, 4: 0x4A9BE0, 5: 0x4A9E50, 6: 0x4AA4F0}
    _HAS_MOVE, _FIND_ROUTE = 0x4AE4D0, 0x4AE690
    # Offsets in the form's method table that these functions call each other through.
    _METHODS = {0x730: 0x4AE690, 0x734: 0x4AE760, 0x738: 0x4AEAE0, 0x73C: 0x4AEE30, 0x740: 0x4AF7F0}

    def __init__(self, image):
        self._image = image
        cpu = self._cpu = Uc(UC_ARCH_X86, UC_MODE_32)
        cpu.mem_map(IMAGE_BASE, _align(len(image.memory)))
        cpu.mem_write(IMAGE_BASE, image.memory)
        cpu.mem_map(0, 0x1000)                      # fs:[0], the exception chain
        cpu.mem_map(_API, 0x10000)
        cpu.mem_map(_STACK, 0x100000)
        cpu.mem_map(_HEAP, 0x100000)
        cpu.mem_map(_RETURN, 0x1000)
        self._board, self._form, self._result = _HEAP, _HEAP + 0x1000, _HEAP + 0x3000
        self._scratch, self._allocated = _HEAP + 0x10000, 0
        methods = _HEAP + 0x2000
        cpu.mem_write(self._BOARD_POINTER, struct.pack("<I", self._board))
        cpu.mem_write(self._form, struct.pack("<I", methods))
        for offset, function in self._METHODS.items():
            cpu.mem_write(methods + offset, struct.pack("<I", function))
        cpu.hook_add(UC_HOOK_CODE, self._runtime, begin=_API, end=_API + 0xFFFF)

    def shift(self, level, board):
        self._load(board)
        self._call(self._SHIFTS[level], self._form)
        cells = struct.iter_unpack("<hhh", self._cpu.mem_read(self._board, 18 * 11 * 6))
        kinds = [kind if used else 0 for used, _picture, kind in cells]
        return [kinds[y * 18:y * 18 + 18] for y in range(11)]

    def has_move(self, board):
        self._load(board)
        self._call(self._HAS_MOVE, self._form, self._result)
        return self._flag()

    def route(self, board, x1, y1, x2, y2):
        """Corner points of the connecting line exactly as the game draws it, or None."""
        self._load(board)
        self._cpu.mem_write(self._result, bytes(4))
        self._call(self._FIND_ROUTE, self._form, x1, y1, x2, y2, self._result)
        if not self._flag():
            return None
        segments = struct.unpack("<h", self._cpu.mem_read(self._ROUTE_SEGMENTS, 2))[0]
        points = struct.unpack("<8f", self._cpu.mem_read(self._ROUTE_POINTS, 32))
        return [(int(points[2 * i]), int(points[2 * i + 1])) for i in range(segments + 1)]

    def _load(self, board):
        cells = (struct.pack("<hhh", -1 if k else 0, k, k) for row in board for k in row)
        self._cpu.mem_write(self._board, b"".join(cells))

    def _flag(self):
        return struct.unpack("<h", self._cpu.mem_read(self._result, 2))[0] == -1

    def _call(self, function, *arguments):
        self._allocated = 0
        stack = struct.pack("<%dI" % (len(arguments) + 1), _RETURN, *arguments)
        self._cpu.mem_write(_STACK + 0x80000, stack)
        self._cpu.reg_write(UC_X86_REG_ESP, _STACK + 0x80000)
        self._cpu.reg_write(UC_X86_REG_FPCW, 0x37F)
        self._cpu.reg_write(UC_X86_REG_FPSW, 0)
        self._cpu.reg_write(UC_X86_REG_FPTAG, 0xFFFF)
        self._cpu.emu_start(function, _RETURN)

    def _runtime(self, cpu, address, _size, _data):
        name = self._image.imports.get(address)
        if name == "__vbaAryConstruct":             # local array from a SAFEARRAY template
            target, template = _argument(cpu, 0), _argument(cpu, 1)
            dimensions, _, element = struct.unpack("<HHI", cpu.mem_read(template, 8))
            count = math.prod(self._image.u32(template + 16 + 8 * d) for d in range(dimensions))
            data = self._scratch + self._allocated
            self._allocated += (count * element + 15) & ~15
            cpu.mem_write(data, bytes(count * element))
            cpu.mem_write(target, bytes(cpu.mem_read(template, 16 + 8 * dimensions)))
            cpu.mem_write(target + 12, struct.pack("<I", data))
            _return(cpu, 2)
        elif name == "__vbaCopyBytes":
            size, target, source = (_argument(cpu, i) for i in range(3))
            cpu.mem_write(target, bytes(cpu.mem_read(source, size)))
            _return(cpu, 3)
        elif name == "__vbaAryDestruct":
            _return(cpu, 2)
        elif name == "__vbaFpR4":                   # only trims precision of ST0
            _return(cpu, 0)
        elif name in ("__vbaFpI2", "__vbaFpI4"):    # CInt(ST0), CLng(ST0)
            _return(cpu, 0, round(_pop_float(cpu)))
        else:
            raise RuntimeError("the game logic called " + str(name))


def random_board(rng, density, kinds):
    """A field with a random share of occupied cells and an empty border."""
    inside = lambda x, y: 1 <= x <= 16 and 1 <= y <= 9
    return [[rng.randint(1, kinds) if inside(x, y) and rng.random() < density else 0
             for x in range(Routines.WIDTH)] for y in range(Routines.HEIGHT)]


def _align(size):
    return (size + 0xFFF) & ~0xFFF


def _argument(cpu, index):
    stack = cpu.reg_read(UC_X86_REG_ESP)
    return struct.unpack("<I", cpu.mem_read(stack + 4 + 4 * index, 4))[0]


def _return(cpu, arguments, value=0):
    stack = cpu.reg_read(UC_X86_REG_ESP)
    cpu.reg_write(UC_X86_REG_EIP, struct.unpack("<I", cpu.mem_read(stack, 4))[0])
    cpu.reg_write(UC_X86_REG_ESP, stack + 4 + 4 * arguments)
    cpu.reg_write(UC_X86_REG_EAX, value & 0xFFFFFFFF)


def _pop_float(cpu):
    status = cpu.reg_read(UC_X86_REG_FPSW)
    top = (status >> 11) & 7
    mantissa, exponent = cpu.reg_read(UC_X86_REG_FP0 + top)
    cpu.reg_write(UC_X86_REG_FPSW, (status & ~(7 << 11)) | (((top + 1) & 7) << 11))
    cpu.reg_write(UC_X86_REG_FPTAG, cpu.reg_read(UC_X86_REG_FPTAG) | (3 << (2 * top)))
    value = mantissa * 2.0 ** ((exponent & 0x7FFF) - 16383 - 63) if mantissa else 0.0
    return -value if exponent & 0x8000 else value


def _cstring(cpu, address):
    text = bytes(cpu.mem_read(address, 256))
    return text[:text.index(0)].decode("latin-1")

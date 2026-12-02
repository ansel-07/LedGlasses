#!/usr/bin/env python3
"""Extrae la clave AES de las gafas desde libAES.so (app oficial "Funky Glasses+").

Uso:
    python3 tools/extract_key.py ruta/a/libAES.so > secrets.properties

La librería está en el split de arquitectura del XAPK/APK oficial
(config.arm64_v8a.apk → lib/arm64-v8a/libAES.so). El script solo LEE el fichero:
busca en la tabla de símbolos dinámicos (.dynsym) la variable global `key`
(16 bytes) y traduce su dirección virtual a un offset del fichero.
"""
import struct
import sys


def read_key(path: str) -> bytes:
    data = open(path, "rb").read()
    if data[:4] != b"\x7fELF" or data[4] != 2 or data[5] != 1:
        raise SystemExit("No es un ELF de 64 bits little-endian")
    e_shoff, = struct.unpack_from("<Q", data, 0x28)
    e_shentsize, e_shnum = struct.unpack_from("<HH", data, 0x3A)
    sections = []
    for i in range(e_shnum):
        off = e_shoff + i * e_shentsize
        _name, sh_type, _flags, sh_addr, sh_offset, sh_size, sh_link, _info, _align, sh_entsize = \
            struct.unpack_from("<IIQQQQIIQQ", data, off)
        sections.append((sh_type, sh_addr, sh_offset, sh_size, sh_link, sh_entsize))
    SHT_DYNSYM = 11
    for sh_type, _addr, sym_off, sym_size, link, entsize in sections:
        if sh_type != SHT_DYNSYM:
            continue
        str_off = sections[link][2]
        for j in range(sym_size // entsize):
            st_name, _info, _other, _shndx, st_value, st_size = struct.unpack_from("<IBBHQQ", data, sym_off + j * entsize)
            end = data.index(b"\0", str_off + st_name)
            if data[str_off + st_name:end] == b"key" and st_size == 16:
                for _t, addr, offset, size, _l, _e in sections:
                    if addr and addr <= st_value < addr + size:
                        return data[offset + st_value - addr: offset + st_value - addr + 16]
    raise SystemExit("No se encontró el símbolo `key` de 16 bytes")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit(__doc__)
    print("glasses.aesKey=" + read_key(sys.argv[1]).hex())

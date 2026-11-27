# Independent PC SOM3 encryption following SystematicSkid/shadow-of-war-save-converter (MIT), used to
# produce a cross-check vector for the Kotlin PcSaveWrapper. Usage: pc_vector.py <plain> <hex id> <out>
import struct, sys, zlib
from cryptography.hazmat.primitives.ciphers import Cipher, algorithms, modes
from cryptography.hazmat.primitives import padding
RAW_KEY = "ad@210766@vac94Cd_?dVt5$alivjz$e"; RAW_IV = b"yuwgb@oftv@gx$t3"
def construct_key(set_data, key_value):
    k = bytearray(RAW_KEY.encode())
    for pos, idx in [(11, 1), (26, 0), (17, 3), (18, 2)]: k[pos] = set_data[idx]
    vb = [(key_value >> s) & 0xFF for s in (24, 16, 8, 0)]
    for pos, idx in [(30, 2), (10, 3), (2, 0), (22, 1)]: k[pos] = vb[idx]
    return bytes(k)
plain = open(sys.argv[1], 'rb').read(); uid = int(sys.argv[2], 16)
crc = struct.pack('<I', zlib.crc32(plain))
p = padding.PKCS7(128).padder(); padded = p.update(plain) + p.finalize()
enc = Cipher(algorithms.AES(construct_key(crc, uid)), modes.CBC(RAW_IV)).encryptor()
body = enc.update(padded) + enc.finalize()
open(sys.argv[3], 'wb').write(b'SOM3' + crc + struct.pack('<II', len(body), len(plain)) + body)

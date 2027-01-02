"""APK Signature Scheme v2で署名する(opensslだけを使う)。

使い方: sign.py 入力.apk 出力.apk 鍵.pem 証明書.pem
minSdkが24以上なので、v2だけで足りる。
"""
import hashlib, struct, subprocess, sys

RSA_PKCS1_SHA256 = 0x0103
V2_BLOCK_ID = 0x7109871A
CHUNK = 1 << 20

def lp(b): return struct.pack("<I", len(b)) + b
def openssl(*args, data=None):
    return subprocess.run(["openssl", *args], input=data, stdout=subprocess.PIPE, check=True).stdout

def content_digest(sections):
    chunks = [s[i:i + CHUNK] for s in sections for i in range(0, len(s), CHUNK)]
    parts = b"".join(hashlib.sha256(b"\xa5" + struct.pack("<I", len(c)) + c).digest() for c in chunks)
    return hashlib.sha256(b"\x5a" + struct.pack("<I", len(chunks)) + parts).digest()

def main(src, dst, key, cert):
    apk = open(src, "rb").read()
    eocd = apk.rfind(b"PK\x05\x06")
    cd_size, cd_off, comment = struct.unpack("<IIH", apk[eocd + 12:eocd + 22])
    assert eocd + 22 + comment == len(apk) and cd_off + cd_size == eocd, "想定外のZIP構造です"
    assert apk[cd_off - 16:cd_off] != b"APK Sig Block 42", "すでに署名されています"
    entries, cd, end = apk[:cd_off], apk[cd_off:eocd], apk[eocd:]

    digest = content_digest([entries, cd, end])
    cert_der = openssl("x509", "-in", cert, "-outform", "DER")
    pub_der = openssl("pkey", "-in", key, "-pubout", "-outform", "DER")
    signed = lp(lp(struct.pack("<I", RSA_PKCS1_SHA256) + lp(digest))) + lp(lp(cert_der)) + lp(b"")
    sig = openssl("dgst", "-sha256", "-sign", key, data=signed)
    signer = lp(signed) + lp(lp(struct.pack("<I", RSA_PKCS1_SHA256) + lp(sig))) + lp(pub_der)
    value = lp(lp(signer))

    pair = struct.pack("<QI", 4 + len(value), V2_BLOCK_ID) + value
    size = struct.pack("<Q", len(pair) + 8 + 16)
    block = size + pair + size + b"APK Sig Block 42"
    end = end[:16] + struct.pack("<I", cd_off + len(block)) + end[20:]
    open(dst, "wb").write(entries + block + cd + end)

main(*sys.argv[1:])

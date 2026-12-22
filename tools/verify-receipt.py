#!/usr/bin/env python3
"""Offline Net Görüntü receipt verifier. Python 3 + OpenSSL; no extraction or network."""
import argparse
import base64
import hashlib
import json
import pathlib
import subprocess
import sys
import tempfile
import zipfile

def require(ok, message):
    if not ok:
        raise ValueError(message)

def digest(stream):
    a, b = hashlib.sha256(), hashlib.sha512()
    size = 0
    for chunk in iter(lambda: stream.read(1024 * 1024), b''):
        a.update(chunk)
        b.update(chunk)
        size += len(chunk)
    return dict(bytes=size, sha256=a.hexdigest(), sha512=b.hexdigest())

def same(actual, expected, label):
    require(all(actual[k] == expected.get(k) for k in actual), label + ': boyut/hash uyuşmuyor')

def strict_json(raw):
    def object_pairs(pairs):
        obj = {}
        for k, v in pairs:
            require(k not in obj, 'Tekrarlı JSON anahtarı: ' + k)
            obj[k] = v
        return obj
    return json.loads(raw, object_pairs_hook=object_pairs)

def verify(receipt, source, output, pinned_key=None):
    with zipfile.ZipFile(receipt) as z, tempfile.TemporaryDirectory() as tmp:
        names = z.namelist()
        require(len(set(names)) == len(names), 'Tekrarlı ZIP girdisi')
        require(len(names) <= 20, 'Beklenmeyen ZIP girdi sayısı')
        def small(name, limit):
            require(z.getinfo(name).file_size <= limit, name + ': boyut sınırı')
            return z.read(name)
        manifest_raw = small('manifest.json', 8 * 1024 * 1024)
        manifest = strict_json(manifest_raw)
        require(manifest['schema'] == 'netgoruntu-verification-v1', 'Desteklenmeyen şema')
        key = pathlib.Path(tmp) / 'public.pem'
        sig = pathlib.Path(tmp) / 'signature.der'
        key.write_bytes(small('public-key.pem', 16384))
        der = subprocess.check_output(['openssl','pkey','-pubin','-in',str(key),'-outform','DER'])
        fingerprint = hashlib.sha256(der).hexdigest()
        if pinned_key:
            require(fingerprint == pinned_key.lower(), 'Güvenilen açık anahtar parmak izi uyuşmuyor')
        def signature(raw, encoded):
            sig.write_bytes(base64.b64decode(encoded, validate=True))
            proc = subprocess.run(['openssl','dgst','-sha256','-verify',str(key),'-signature',str(sig)],
                                  input=raw, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
            require(proc.returncode == 0, 'ECDSA imzası doğrulanamadı')
        signature(manifest_raw, small('manifest.sig.base64', 8192).strip())
        files = manifest['files']
        required = {'audit.jsonl','source-metadata.json','frames.tsv','engine-version.txt','public-key.pem'}
        require(required <= set(files), 'İmzalı zorunlu dosya eksik')
        require(set(names) == set(files) | {'manifest.json','manifest.sig.base64','VERIFY.txt'}, 'İmzalanmamış/beklenmeyen ZIP girdisi')
        for name, expected in files.items():
            with z.open(name) as stream:
                same(digest(stream), expected, name)
        for path, expected, label in [(source,manifest['source_reference'],'Kaynak'),(output,manifest['output'],'MP4')]:
            with open(path,'rb') as stream:
                same(digest(stream),expected,label)
        # New receipts bind the exact decoded-and-verified MP4 to the signed preparation event.
        is_v5 = str(manifest.get('version','')).split('.')[0] == '5'
        prepared = manifest.get('processing', {}).get('prepared_output_digest')
        if is_v5:
            require(isinstance(prepared, dict), 'Hazırlanan MP4 hash kaydı eksik')
            same({k:manifest['output'][k] for k in ('bytes','sha256','sha512')}, prepared, 'Hazırlanan MP4')
        prepared_seen = exported_seen = False
        prior, seq = 'GENESIS', 0
        with z.open('audit.jsonl') as stream:
            while True:
                line = stream.readline(8 * 1024 * 1024 + 1)
                if not line:
                    break
                require(len(line) <= 8 * 1024 * 1024, 'Günlük satırı çok büyük')
                entry = strict_json(line)
                raw = entry['payload'].encode('utf-8')
                payload = strict_json(raw)
                seq += 1
                current = hashlib.sha256(raw).hexdigest()
                require(entry['sha256'] == current and payload['sequence'] == seq
                        and payload['previous_sha256'] == prior and payload['case_id'] == manifest['case_id'],
                        'Günlük zinciri uyuşmuyor: ' + str(seq))
                signature(raw,entry['signature_ecdsa_sha256'])
                if is_v5:
                    details = payload.get('details', {})
                    if payload.get('event') == 'MP4_PREPARED' and details == manifest['processing']:
                        prepared_seen = True
                    if prepared_seen and payload.get('event') == 'MP4_EXPORTED' and details == manifest['output']:
                        exported_seen = True
                prior = current
        require(seq == manifest['audit_entries'] and prior == manifest['audit_head_sha256'], 'Günlük sonu uyuşmuyor')
        if is_v5:
            require(prepared_seen and exported_seen, 'İmzalı hazırlama/aktarım kaydı uyuşmuyor')
        return fingerprint, seq

def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--receipt', required=True)
    p.add_argument('--source', required=True)
    p.add_argument('--output', required=True)
    p.add_argument('--public-key-sha256', help='Bağımsız güvenilir kaynaktan alınmış DER SHA-256 parmak izi')
    a = p.parse_args()
    try:
        fp, n = verify(a.receipt,a.source,a.output,a.public_key_sha256)
    except (ValueError, KeyError, TypeError, OSError, zipfile.BadZipFile, subprocess.SubprocessError) as exc:
        print('BAŞARISIZ:',exc,file=sys.stderr)
        return 1
    print('DOĞRULANDI: kaynak, MP4, paket hashleri ve',n,'imzalı günlük kaydı.')
    print('Açık anahtar SHA-256 (DER):',fp)
    print('Anahtar bağımsız olarak eşleştirildi.' if a.public_key_sha256 else 'UYARI: Anahtar kimliği bağımsız doğrulanmadı; yalnız paket içi imza tutarlılığı.')
    print('Yerel saat güvenilir zaman damgası veya hukuki onay değildir.')
    return 0

if __name__ == '__main__':
    sys.exit(main())


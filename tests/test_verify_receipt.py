import base64
import hashlib
import json
import pathlib
import subprocess
import sys
import tempfile
import zipfile

ROOT = pathlib.Path(__file__).resolve().parents[1]
def run(*args, **kw): return subprocess.run(args, check=True, **kw)
def digest(data):
    return dict(bytes=len(data),sha256=hashlib.sha256(data).hexdigest(),sha512=hashlib.sha512(data).hexdigest())
with tempfile.TemporaryDirectory() as work:
    d = pathlib.Path(work)
    k = d/'key.pem'
    run('openssl','genpkey','-algorithm','EC','-pkeyopt','ec_paramgen_curve:P-256','-out',str(k))
    key = subprocess.check_output(['openssl','pkey','-in',str(k),'-pubout'])
    def sign(data):
        return base64.b64encode(subprocess.check_output(['openssl','dgst','-sha256','-sign',str(k)],input=data)).decode()
    source, output = b'original', b'derived'
    (d/'source').write_bytes(source)
    (d/'output').write_bytes(output)
    payload = json.dumps(dict(sequence=1,previous_sha256='GENESIS',case_id='case',event='TEST'))
    head = hashlib.sha256(payload.encode()).hexdigest()
    entry = json.dumps(dict(payload=payload,sha256=head,signature_ecdsa_sha256=sign(payload.encode())))+'\n'
    files = {'audit.jsonl':entry.encode(),'source-metadata.json':b'{}','frames.tsv':b'frame\n','engine-version.txt':b'test','public-key.pem':key}
    manifest = dict(schema='netgoruntu-verification-v1',case_id='case',source_reference=digest(source),output=digest(output),
                    files={name:digest(data) for name,data in files.items()},audit_entries=1,audit_head_sha256=head)
    raw = json.dumps(manifest).encode()
    package = {**files,'manifest.json':raw,'manifest.sig.base64':sign(raw).encode(),'VERIFY.txt':b'notice'}
    def write(items):
        with zipfile.ZipFile(d/'receipt.zip','w') as z:
            for name,data in items.items(): z.writestr(name,data)
    command = [sys.executable,str(ROOT/'tools/verify-receipt.py'),'--receipt',str(d/'receipt.zip'),'--source',str(d/'source'),'--output',str(d/'output')]
    write(package)
    assert subprocess.run(command).returncode == 0
    assert subprocess.run(command+['--public-key-sha256','0'*64]).returncode != 0
    for name, bad in [('manifest.sig.base64',b'bad'),('audit.jsonl',b'changed'),('manifest.json',raw+b' ')]:
        write({**package,name:bad})
        assert subprocess.run(command).returncode != 0
    write(package)
    (d/'source').write_bytes(b'bad')
    assert subprocess.run(command).returncode != 0
    print('PASS receipt verification and tamper detection')

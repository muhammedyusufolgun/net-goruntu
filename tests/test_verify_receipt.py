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


    # Signed v5 manifest must trace the output to the prepared and exported events.
    (d/'source').write_bytes(source)
    details = dict(recipe={'sharpness':20},prepared_output_digest=digest(output))
    output_details = dict(**digest(output),destination_readback_sha256_verified=True)
    def v5_package(preparation, processing):
        prior = 'GENESIS'
        lines = []
        for seq, event, data in [(1,'MP4_PREPARED',preparation),(2,'MP4_EXPORTED',output_details)]:
            raw = json.dumps(dict(sequence=seq,previous_sha256=prior,case_id='case',event=event,details=data))
            prior = hashlib.sha256(raw.encode()).hexdigest()
            lines.append(json.dumps(dict(payload=raw,sha256=prior,signature_ecdsa_sha256=sign(raw.encode()))))
        v5_files = {**files,'audit.jsonl':('\n'.join(lines)+'\n').encode()}
        v5_manifest = dict(manifest, version='5.0.0', output=output_details, processing=processing,
                           audit_entries=2, audit_head_sha256=prior, files={n:digest(b) for n,b in v5_files.items()})
        raw = json.dumps(v5_manifest).encode()
        return {**v5_files,'manifest.json':raw,'manifest.sig.base64':sign(raw).encode(),'VERIFY.txt':b'notice'}
    write(v5_package(details,details)); assert subprocess.run(command).returncode == 0
    write(v5_package(dict(details, recipe={'sharpness':30}),details)); assert subprocess.run(command).returncode != 0
    bad_details = dict(details,prepared_output_digest=digest(b'changed'))
    write(v5_package(bad_details,bad_details)); assert subprocess.run(command).returncode != 0
    print('PASS version 5 prepared output digest and signed event linkage')

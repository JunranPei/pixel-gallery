"""Verify delivered native ABI/alignment, signing, and immutable file digests."""
from pathlib import Path
import argparse, hashlib, json, struct, subprocess, zipfile

def verify_dynamic_interface(archive):
    required = {b'dynamic-open\0', b'dynamic-close\0', b'VIEWER_DIAGNOSTICS_CONTROL\0'}
    for entry in archive.namelist():
        if entry.startswith('classes') and entry.endswith('.dex'):
            dex = archive.read(entry)
            required = {command for command in required if command not in dex}
    if required:
        missing = ', '.join(sorted(command[:-1].decode('ascii') for command in required))
        raise RuntimeError(f'APK is missing the dynamic listener interface: {missing}')

def main():
    p=argparse.ArgumentParser();p.add_argument('--apk',type=Path,required=True);p.add_argument('--exe',type=Path,required=True)
    p.add_argument('--output',type=Path,required=True);p.add_argument('--build-tools',default='D:/Android_Studio_Sdk/build-tools/35.0.0');a=p.parse_args()
    report=dict(files={},native={})
    for path in (a.apk,a.exe):report['files'][path.name]=dict(bytes=path.stat().st_size,sha256=hashlib.sha256(path.read_bytes()).hexdigest())
    with zipfile.ZipFile(a.apk) as archive:
        verify_dynamic_interface(archive)
        for name in archive.namelist():
            if not name.endswith(('/libgallery_agent.so','/libgallery_diag_loader.so')):continue
            data=archive.read(name);assert data[:4]==b'\x7fELF'
            machine=struct.unpack_from('<H',data,18)[0]
            expected={'arm64-v8a':183,'x86_64':62,'armeabi-v7a':40,'x86':3}[name.split('/')[1]]
            assert machine==expected
            if data[4]==2:
                offset=struct.unpack_from('<Q',data,32)[0];size,count=struct.unpack_from('<HH',data,54);align_offset=48;align_format='<Q'
            else:
                offset=struct.unpack_from('<I',data,28)[0];size,count=struct.unpack_from('<HH',data,42);align_offset=28;align_format='<I'
            alignments=[struct.unpack_from(align_format,data,offset+i*size+align_offset)[0] for i in range(count)
                        if struct.unpack_from('<I',data,offset+i*size)[0]==1]
            assert alignments and min(alignments)>=16384
            report['native'][name]=dict(machine=machine,alignments=alignments,sha256=hashlib.sha256(data).hexdigest())
    libraries = {'libgallery_agent.so', 'libgallery_diag_loader.so'}
    abis = {name.split('/')[1] for name in report['native']}
    assert abis and all(libraries <= {Path(name).name for name in report['native'] if name.split('/')[1] == abi} for abi in abis)
    tools=Path(a.build_tools)
    report['signing']=subprocess.check_output([str(tools/'apksigner.bat'),'verify','--print-certs',str(a.apk)]).decode()
    badging=subprocess.check_output([str(tools/'aapt.exe'),'dump','badging',str(a.apk)]).decode()
    report['manifest']=[line for line in badging.splitlines() if line.startswith(('package:','native-code:','application-debuggable'))]
    assert not any(line.startswith('application-debuggable') for line in report['manifest'])
    a.output.write_text(json.dumps(report,indent=2),encoding='utf-8')
    print(json.dumps(dict(files=report['files'],manifest=report['manifest'],nativeLibraries=len(report['native'])),indent=2))

if __name__=='__main__':main()

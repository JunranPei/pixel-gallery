"""Bundle the pinned Java bridge with the reviewed Android 16 GC compatibility fix."""
from pathlib import Path
import hashlib, json, subprocess

ROOT=Path(__file__).resolve().parents[2]
HERE=Path(__file__).resolve().parent
ORIGINAL='ee119401893ab7353525fe181c99554cd13776c10a47e24ebf29c2d0de28a11c'
PATCHED='96375e88a2f48d7336295ae362e40b66315cbe518d00b8bfe7115513e3177d10'
PATCH='5d00cc2e60f234db626794ee19ef390e6d7bff62b8b699f605b129683a0c6d1e'
def digest(path):return hashlib.sha256(path.read_bytes()).hexdigest()
def main():
    source=HERE/'node_modules/frida-java-bridge/lib/android.js'
    patch=HERE/'android16-gc.patch'
    if digest(patch)!=PATCH:raise RuntimeError('Compatibility patch checksum mismatch')
    if digest(source)==ORIGINAL:
        subprocess.run(['git','apply','--directory=tools/dynamic_listener/node_modules/frida-java-bridge',str(patch)],cwd=ROOT,check=True)
    if digest(source)!=PATCHED:raise RuntimeError('Unexpected Java bridge source; use the locked npm dependencies')
    subprocess.run([str(HERE/'node_modules/.bin/esbuild.cmd'),str(HERE/'agent.js'),'--bundle','--format=iife',
                    '--platform=neutral','--target=es2020','--outfile='+str(HERE/'agent.bundle.js')],cwd=ROOT,check=True)
    manifest=dict(frida='17.26.3',javaBridge='7.0.13',compatibilitySource='https://github.com/frida-packages/frida-java-bridge/pull/394',
                  compatibilityCommit='759ab0c8ed404b2b71d9295e362991be5a01963f',patchSha256=PATCH,
                  patchedAndroidSourceSha256=PATCHED,bundleSha256=digest(HERE/'agent.bundle.js'))
    (HERE/'agent-manifest.json').write_text(json.dumps(manifest,indent=2)+'\n',encoding='utf-8')
    print('Built Android 16 compatible agent',manifest['bundleSha256'])

if __name__=='__main__':main()

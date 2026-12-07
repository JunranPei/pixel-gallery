"""Package the desktop app and editable tasks; never installs a phone package."""
from pathlib import Path
import argparse, shutil, subprocess, sys, json, hashlib

ROOT=Path(__file__).resolve().parents[2]
def main():
    p=argparse.ArgumentParser();p.add_argument('--output',type=Path,required=True);a=p.parse_args()
    target=a.output.resolve();target.mkdir(parents=True,exist_ok=True)
    assets=Path(__file__).resolve().parent
    if not (assets/'agent.bundle.js').is_file():raise RuntimeError('Build agent.bundle.js first')
    manifest=json.loads((assets/'agent-manifest.json').read_text())
    if hashlib.sha256((assets/'agent.bundle.js').read_bytes()).hexdigest()!=manifest['bundleSha256']:
        raise RuntimeError('Agent bundle differs from the compatibility manifest; run build_agent.py')
    work=ROOT/'build/dynamic-listener/desktop';work.mkdir(parents=True,exist_ok=True)
    command=[sys.executable,'-m','PyInstaller','--noconfirm','--onefile','--windowed','--name','GalleryListener',
             '--paths',str(ROOT/'tools'),'--hidden-import','dynamic_listener.gui','--collect-all','frida',
             '--distpath',str(target),'--workpath',str(work/'work'),'--specpath',str(work),'--log-level','WARN']
    for name in ('agent.bundle.js','agent-manifest.json','zoom-task.json','window-task.json'):
        command+=['--add-data',str(assets/name)+';dynamic_listener']
    command.append(str(ROOT/'tools/相册诊断监听器.pyw'))
    subprocess.run(command,cwd=ROOT,check=True)
    for name in ('zoom-task.json','window-task.json','README.md','agent-manifest.json'):shutil.copy2(assets/name,target/name)
    notices=ROOT/'build/dynamic-listener/notices'
    if notices.exists():shutil.copytree(notices,target/'notices',dirs_exist_ok=True)
    print(target/'GalleryListener.exe')

if __name__=='__main__':main()

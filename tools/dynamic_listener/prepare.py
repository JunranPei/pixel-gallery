"""Fetch pinned Gadget binaries and build the small, lazily loaded JNI loader."""
from pathlib import Path
import argparse, hashlib, json, lzma, os, subprocess, sys, urllib.request

VERSION = '17.26.3'
NDK_VERSION = '28.2.13676358'
ROOT = Path(__file__).resolve().parents[2]
ABIS = {'arm64-v8a': ('arm64', 'aarch64-linux-android'),
        'x86_64': ('x86_64', 'x86_64-linux-android'),
        'armeabi-v7a': ('arm', 'armv7a-linux-androideabi'), 'x86': ('x86', 'i686-linux-android')}

def main():
    p = argparse.ArgumentParser()
    p.add_argument('--sdk', type=Path, default=(
        os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT') or
        ('D:/Android_Studio_Sdk' if sys.platform == 'win32' else None)))
    p.add_argument('--ndk-version', default=NDK_VERSION)
    p.add_argument('--output', type=Path, default=ROOT / 'build/dynamic-listener')
    p.add_argument('--abis', nargs='+', choices=ABIS, default=['arm64-v8a', 'x86_64'])
    a = p.parse_args()
    if a.sdk is None:
        p.error('Set ANDROID_HOME or pass --sdk')
    host = {'win32': 'windows-x86_64', 'linux': 'linux-x86_64', 'darwin': 'darwin-x86_64'}.get(sys.platform)
    if host is None:
        p.error(f'Unsupported NDK host: {sys.platform}')
    compiler = a.sdk / 'ndk' / a.ndk_version / 'toolchains/llvm/prebuilt' / host / 'bin'
    compiler /= 'clang.exe' if sys.platform == 'win32' else 'clang'
    if not compiler.is_file():
        p.error(f'NDK {a.ndk_version} compiler not found: {compiler}')
    out = a.output
    out.mkdir(parents=True, exist_ok=True)
    headers = {'User-Agent': 'PixelGallery-build'}
    release = json.load(urllib.request.urlopen(urllib.request.Request(
        f'https://api.github.com/repos/frida/frida/releases/tags/{VERSION}', headers=headers)))
    manifest = {}
    for abi in a.abis:
        arch, triple = ABIS[abi]
        asset = next(x for x in release['assets'] if x['name'] == f'frida-gadget-{VERSION}-android-{arch}.so.xz')
        packed = out/asset['name']
        if not packed.exists():
            print('Downloading', asset['name'], flush=True)
            with urllib.request.urlopen(urllib.request.Request(asset['browser_download_url'], headers=headers)) as response:
                packed.write_bytes(response.read())
        digest = hashlib.sha256(packed.read_bytes()).hexdigest()
        if asset.get('digest') and asset['digest'] != 'sha256:'+digest:
            raise ValueError('Gadget checksum mismatch: '+abi)
        folder = out/'jniLibs'/abi
        folder.mkdir(parents=True, exist_ok=True)
        library = folder/'libgallery_agent.so'
        library.write_bytes(lzma.decompress(packed.read_bytes()))
        subprocess.run([str(compiler), f'--target={triple}26', '-shared', '-fPIC', '-Oz',
                        '-Wl,-z,max-page-size=16384', '-Wl,-z,common-page-size=16384',
                        str(Path(__file__).with_name('loader.c')), '-ldl', '-o', str(folder/'libgallery_diag_loader.so')], check=True)
        manifest[abi] = dict(version=VERSION, url=asset['browser_download_url'], compressedSha256=digest,
                             sha256=hashlib.sha256(library.read_bytes()).hexdigest(), bytes=library.stat().st_size)
        print(abi, manifest[abi]['bytes'], 'bytes', flush=True)
    (out/'manifest.json').write_text(json.dumps(manifest, indent=2), encoding='utf-8')

if __name__ == '__main__': main()

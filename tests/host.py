"""Build and run the pinned JVM test suite. Requires an Android SDK, JDK 21, Python 3 and curl."""
import hashlib
import os
import pathlib
import subprocess
import tempfile
import zipfile
from concurrent.futures import ThreadPoolExecutor

root = pathlib.Path(__file__).resolve().parent.parent
assets = root / 'app/src/main'
sdk = pathlib.Path(os.environ['ANDROID_HOME'])
jar = sdk / 'platforms/android-35/android.jar'
tools = sdk / 'build-tools' / os.environ.get('BUILD_TOOLS', '35.0.0')
cache = pathlib.Path(os.environ.get('TEST_CACHE', root / 'build-test-cache')).resolve()
cache.mkdir(exist_ok=True, parents=True)
work = pathlib.Path(tempfile.mkdtemp(prefix='build-host-', dir=root))
os.chdir(work)


def load(line):
    sha, url = line.split()
    f = cache / url.split('/')[-1]
    if not f.exists():
        subprocess.run(['curl', '-fsSL', '--retry', '2', url, '-o', f], check=True)
    h = hashlib.sha256()
    with f.open('rb') as resource:
        for chunk in iter(lambda: resource.read(1 << 20), b''):
            h.update(chunk)
    if h.hexdigest() != sha:
        raise RuntimeError(f'Checksum failed for {f}')
    if f.suffix == '.aar':
        classes = work / (f.stem + '.jar')
        with zipfile.ZipFile(f) as z:
            classes.write_bytes(z.read('classes.jar'))
        return classes
    return f


if not (root / 'dist/LARP-RPC.apk').exists():
    subprocess.run([root / 'build.sh'], check=True)
with ThreadPoolExecutor(5) as pool:
    jars = list(pool.map(load, (root / 'tests/jvm-deps.txt').read_text().splitlines()))
classpath = os.pathsep.join(['.', 'classes'] + [str(x) for x in jars if not x.name.startswith('android-all')])
config = work / 'com/android/tools/test_config.properties'
config.parent.mkdir(parents=True)
config.write_text(f"""android_merged_manifest={assets}/AndroidManifest.xml
android_merged_resources={assets}/res
android_merged_assets={assets}/assets
android_resource_apk={root}/dist/LARP-RPC.apk
android_custom_package=app.larp.rpc
""")
gen = work / 'gen'
gen.mkdir()
for src in (assets / 'aidl').rglob('*.aidl'):
    subprocess.run([tools / 'aidl', '--lang=java', '-I'+str(assets/'aidl'), '-o'+str(gen), src], check=True)
subprocess.run([tools / 'aapt2','compile','--dir',assets/'res','-o','res.zip'], check=True)
subprocess.run([tools / 'aapt2','link','-I',jar,'--manifest',assets/'AndroidManifest.xml',
                '--java',gen,'-o','resources.apk','res.zip'], check=True)
tests = ['Screens','Interactions','Integration']
subprocess.run(['javac', '-encoding','UTF-8','-proc:none','-cp',classpath+os.pathsep+str(jar),'-d','classes',
                *(assets/'java').rglob('*.java'), *gen.rglob('*.java'),
                *(root / 'tests' / (test + '.java') for test in tests)],check=True)
framework = next(x for x in jars if x.name.startswith('android-all-instrumented-15-'))
print('Rendering to',work,flush=True)
subprocess.run(['java','-XX:ActiveProcessorCount=3','-Xmx2g','-Drobolectric.offline=true',
                '-Drobolectric.dependency.dir='+str(cache),'-cp',classpath+os.pathsep+str(framework),
                'org.junit.runner.JUnitCore',*('app.larp.rpc.'+test for test in tests)],check=True)

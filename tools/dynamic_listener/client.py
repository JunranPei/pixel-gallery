"""Host-side runtime tasks. Only the authenticated ADB bridge can load the engine."""
from pathlib import Path
import argparse, json, sys, time, queue, threading, hashlib
from tempfile import NamedTemporaryFile

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from viewer_listener import Listener

def bounded(function, *args, timeout=15, **kwargs):
    result = queue.Queue()
    def work():
        try: result.put((True,function(*args,**kwargs)))
        except Exception as error: result.put((False,error))
    threading.Thread(target=work,daemon=True).start()
    try: ok, value = result.get(timeout=timeout)
    except queue.Empty: raise TimeoutError('动态引擎未在规定时间内响应；请检查进程和连接状态。')
    if not ok: raise value
    return value

class Remote:
    def __init__(self, agent): self.agent=agent
    def __getattr__(self,name): return lambda *args: bounded(getattr(self.agent.exports_sync,name),*args)

class DynamicListener(Listener):
    def __init__(self, *args, **kwargs):
        super().__init__(*args, **kwargs)
        self.session = self.agent = self.device = self.rpc = None
        self.local_port = None
        self.engine_open = False
        self.task = None
        self.messages=[]
        self.message_lock=threading.Lock()
        self.message_dropped=0
        self.endpoint=None

    @property
    def needs_cleanup(self):
        return self.engine_open or any(resource is not None for resource in (
            self.agent, self.session, self.endpoint, self.local_port))

    def _on_message(self,message,data):
        with self.message_lock:
            if len(self.messages)<1000:self.messages.append(message)
            else:self.message_dropped+=1

    def _load_agent(self):
        bundle = Path(__file__).with_name('agent.bundle.js')
        manifest=json.loads(bundle.with_name('agent-manifest.json').read_text(encoding='utf-8'))
        raw=bundle.read_bytes()
        if hashlib.sha256(raw).hexdigest()!=manifest['bundleSha256'] or manifest.get('compatibilityCommit')!='759ab0c8ed404b2b71d9295e362991be5a01963f':
            raise RuntimeError('动态脚本与兼容性清单不一致，请重新构建电脑端脚本。')
        self.agent = bounded(self.session.create_script,raw.decode('utf-8'), name='GalleryRuntimeInspector')
        self.agent.on('message',self._on_message)
        bounded(self.agent.load)
        self.rpc = Remote(self.agent)

    def connect(self, endpoint_factory=None, capture_to=None):
        import frida
        if self.agent is not None and self.rpc is not None:
            return self.rpc.capabilities()
        if self.needs_cleanup:
            errors = self.disconnect(close_engine=True)
            if errors:
                raise RuntimeError('；'.join(errors))
        status = self.status()
        if not status.get('interfaceOpen'): raise RuntimeError('请先打开本体的允许外部监听开关。')
        snapshot = str(self.collect(capture_to)) if capture_to is not None else None
        if not status.get('dynamic',{}).get('available'):
            saved=('现场已保存到 '+snapshot+'。') if snapshot is not None else ''
            raise RuntimeError(saved+'当前本体不支持通用动态监听，需要使用集成通用引擎的版本。')
        try:
            response = self.request('dynamic-open')
            self.engine_open = True
            settings = response['dynamic']
            self.local_port = int(self.run('forward', 'tcp:0', 'tcp:'+str(settings['port'])).strip())
            endpoint = endpoint_factory(self.local_port) if endpoint_factory else '127.0.0.1:'+str(self.local_port)
            self.endpoint=endpoint
            self.device = bounded(frida.get_device_manager().add_remote_device,endpoint, token=settings['token'])
            processes = bounded(self.device.enumerate_processes)
            if not any(p.pid == self.pid for p in processes): raise RuntimeError('动态引擎的进程与连接的本体不一致。')
            self.session = bounded(self.device.attach,self.pid, persist_timeout=86400)
            self._load_agent()
            result = self.rpc.capabilities()
            if snapshot is not None:result['snapshotDirectory']=snapshot
            if result['pid'] != self.pid: raise RuntimeError('动态引擎 PID 不一致。')
            return result
        except Exception as error:
            cleanup_errors = self.disconnect(close_engine=True)
            if cleanup_errors:
                raise RuntimeError(f'{error}；清理未完成：' + '；'.join(cleanup_errors)) from error
            raise

    def inspect(self, spec): return self.rpc.inspect(spec)
    def describe(self, name): return self.rpc.describe(name)

    def export_log(self, destination):
        if not self.task or not self.task.get('outputPath'):
            raise RuntimeError('当前任务未保存手机记录。请先安装启用 recordToFile 的任务。')
        result = self.rpc.exportlog()
        data = result.pop('content').encode('utf-8')
        destination = Path(destination)
        with NamedTemporaryFile(dir=destination.parent, delete=False) as temporary:
            temporary_path = Path(temporary.name)
            try:
                temporary.write(data)
                temporary.close()
                temporary_path.replace(destination)
            finally:
                temporary.close()
                temporary_path.unlink(missing_ok=True)
        return dict(result, savedTo=str(destination), bytes=len(data))

    def install(self, spec):
        # Resolve the new targets before removing an existing working task.
        self.rpc.validate(spec)
        if self.task is not None:self.remove()
        self.task = self.rpc.install(spec)
        return self.task
    def read_events(self):
        result=self.rpc.read()
        with self.message_lock:
            result['messages']=self.messages
            result['messageDropped']=self.message_dropped
            self.messages=[]
        return result
    def remove(self):
        recorded=self.read_events()
        result=self.rpc.remove()
        bounded(self.agent.unload)
        self.agent=None
        self._load_agent()
        self.task=None
        result['recorded']=recorded
        return result
    def evaluate(self, name, source):
        if self.task is None:self.task={'taskId':'custom-script'}
        return self.rpc.evaluate(name, source)
    def resume(self):
        # Frida's persistent session retains probes during a temporary USB disconnect.
        return bounded(self.session.resume)
    def disconnect(self, close_engine=False):
        errors = []

        def cleanup(label, action):
            try:
                action()
                return True
            except Exception as error:
                errors.append(f'{label}：{error}')
                return False

        if self.agent is not None:
            if self.rpc is not None:
                cleanup('撤除任务', self.rpc.remove)
            if cleanup('卸载脚本', lambda: bounded(self.agent.unload)):
                self.agent = self.rpc = None
                self.task = None
        if self.session is not None and cleanup('断开会话', lambda: bounded(self.session.detach)):
            self.session = self.agent = self.rpc = None
            self.task = None
        if self.endpoint is not None:
            def remove_device():
                import frida
                bounded(frida.get_device_manager().remove_remote_device, self.endpoint)
            if cleanup('移除设备连接', remove_device):
                self.endpoint = self.device = self.session = self.agent = self.rpc = None
                self.task = None
        if close_engine and self.engine_open:
            if cleanup('关闭手机端引擎', lambda: self.request('dynamic-close')):
                self.engine_open = False
                self.session = self.agent = self.rpc = None
                self.task = None
        if self.local_port is not None:
            if cleanup('移除端口转发', lambda: self.run('forward', '--remove', 'tcp:'+str(self.local_port))):
                self.local_port = None
        return errors


def main(argv=None):
    p = argparse.ArgumentParser()
    p.add_argument('--serial', required=True)
    p.add_argument('--package', default='com.pixel.gallery.multitask')
    p.add_argument('--output', required=True)
    p.add_argument('--inspect', type=Path)
    p.add_argument('--task', type=Path)
    p.add_argument('--script', type=Path)
    p.add_argument('--seconds', type=int, default=10)
    a = p.parse_args(argv)
    result = {}; client = DynamicListener(a.serial, a.package)
    try:
        result['capabilities'] = client.connect(capture_to=Path(a.output).parent)
        if a.inspect: result['inspection'] = client.inspect(json.loads(a.inspect.read_text(encoding='utf-8')))
        if a.task:
            result['installed'] = client.install(json.loads(a.task.read_text(encoding='utf-8')))
            time.sleep(a.seconds)
            result['recorded'] = client.read_events()
        if a.script: result['script'] = client.evaluate(a.script.name, a.script.read_text(encoding='utf-8'))
    except Exception as error:
        result['error']=str(error)
    finally:
        try:result['cleanupErrors'] = client.disconnect(close_engine=True)
        except Exception as error:result['cleanupErrors']=[str(error)]
        destination=Path(a.output);destination.parent.mkdir(parents=True,exist_ok=True)
        destination.write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding='utf-8')
    if result.get('error') or result.get('cleanupErrors'):raise RuntimeError(result.get('error') or result['cleanupErrors'])

if __name__ == '__main__': main()

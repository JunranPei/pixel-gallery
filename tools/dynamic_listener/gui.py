"""Desktop controls for configurable runtime inspection; no phone companion APK."""
import json, queue, threading
from pathlib import Path
from .client import DynamicListener

def open_window(parent, serial, package, output_directory):
    import tkinter as tk
    from tkinter import ttk, filedialog
    window = tk.Toplevel(parent); window.title('通用动态监听'); window.geometry('930x750')
    frame = ttk.Frame(window, padding=12); frame.pack(fill='both', expand=True)
    ttk.Label(frame, text='设备 '+serial+'    应用 '+package).pack(anchor='w')
    state = tk.StringVar(value='连接后可查询对象、下发监测任务或运行脚本。')
    ttk.Label(frame, textvariable=state, wraplength=890).pack(anchor='w', pady=6)
    ttk.Label(frame, text='监测配置 JSON，可编辑类、方法、参数类型和字段，也可载入配置文件。').pack(anchor='w')
    editor = tk.Text(frame, height=1, width=1, undo=True); editor.pack(fill='both', expand=True)
    editor.insert('1.0', json.dumps(dict(className='com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView',
        fields=['scale','sWidth','sHeight'], limit=10), indent=2))
    presets=ttk.Frame(frame);presets.pack(fill='x',pady=4)
    def preset(name):
        editor.delete('1.0','end');editor.insert('1.0',Path(__file__).with_name(name).read_text(encoding='utf-8'))
    ttk.Button(presets,text='缩放记忆配置',command=lambda:preset('zoom-task.json')).pack(side='left')
    ttk.Button(presets,text='窗口生命周期配置',command=lambda:preset('window-task.json')).pack(side='left',padx=6)
    controls = ttk.Frame(frame); controls.pack(fill='x', pady=8)
    results = tk.Text(frame, height=1, width=1, wrap='word'); results.pack(fill='both', expand=True)
    tasks = queue.Queue(); client = DynamicListener(serial, package); buttons = []; closing = False; busy = False; close_requested = False
    latest = {}

    def operate(action):
        nonlocal busy
        if busy: return
        try: spec = json.loads(editor.get('1.0', 'end')) if action in ('inspect','install','describe') else None
        except ValueError as error: state.set('配置不是有效 JSON。'+str(error)); return
        script_path = filedialog.askopenfilename(filetypes=[('JavaScript','*.js')]) if action == 'script' else None
        if action == 'script' and not script_path: return
        log_path = None
        if action == 'export':
            task = client.task or {}
            if not task.get('outputPath'):
                state.set('当前任务未保存手机记录。请先安装启用 recordToFile 的任务。')
                return
            log_path = filedialog.asksaveasfilename(
                initialdir=output_directory, initialfile=Path(task['outputPath']).name,
                defaultextension='.jsonl', filetypes=[('JSON Lines', '*.jsonl')], parent=window,
            )
            if not log_path:
                return
        busy=True
        for button in buttons: button.configure(state='disabled')
        state.set('正在执行…')
        def work():
            try:
                if action == 'connect': result = client.connect(capture_to=output_directory)
                elif action == 'close':
                    errors = client.disconnect(close_engine=True)
                    if errors: raise RuntimeError('；'.join(errors))
                    result = {'cleanupErrors': []}
                elif client.agent is None: raise RuntimeError('请先连接动态引擎。')
                elif action == 'inspect': result = client.inspect(spec)
                elif action == 'describe': result = client.describe(spec['className'])
                elif action == 'install': result = client.install(spec)
                elif action == 'read': result = client.read_events()
                elif action == 'export': result = client.export_log(log_path)
                elif action == 'remove': result = client.remove()
                elif action == 'resume': result = client.resume() or {'resumed': True}
                elif action == 'script': result = client.evaluate(Path(script_path).name, Path(script_path).read_text(encoding='utf-8'))
                tasks.put((True, action, result))
            except Exception as error: tasks.put((False, action, str(error)))
        threading.Thread(target=work, daemon=True).start()
        window.after(100, drain)

    for index,(label, action) in enumerate([('连接引擎','connect'),('查看类成员','describe'),('查询对象','inspect'),('安装任务','install'),
                          ('读取事件','read'),('撤除任务','remove'),('恢复连接','resume'),('运行脚本','script'),('关闭引擎','close')]):
        b = ttk.Button(controls, text=label, command=lambda a=action:operate(a))
        b.grid(row=index//5,column=index%5,sticky='ew',padx=2,pady=2);buttons.append(b)
    for index in range(5):controls.columnconfigure(index,weight=1)
    files = ttk.Frame(frame); files.pack(fill='x', pady=6)
    def load():
        path = filedialog.askopenfilename(filetypes=[('JSON','*.json')])
        if path:
            editor.delete('1.0','end'); editor.insert('1.0',Path(path).read_text(encoding='utf-8'))
    def save():
        path = filedialog.asksaveasfilename(initialdir=output_directory, defaultextension='.json')
        if path: Path(path).write_text(json.dumps(latest,ensure_ascii=False,indent=2),encoding='utf-8')
    def save_config():
        path=filedialog.asksaveasfilename(defaultextension='.json',filetypes=[('JSON','*.json')])
        if path:Path(path).write_text(editor.get('1.0','end').strip()+'\n',encoding='utf-8')
    ttk.Button(files,text='载入配置',command=load).pack(side='left')
    ttk.Button(files,text='保存配置',command=save_config).pack(side='left',padx=6)
    ttk.Button(files,text='保存结果',command=save).pack(side='left',padx=6)
    export = ttk.Button(files, text='导出手机记录', command=lambda: operate('export'))
    export.pack(side='left')
    buttons.append(export)
    ttk.Label(frame,text='临时拔线后任务保留最多 24 小时；重新连接后点击“恢复连接”。关闭此面板会撤除任务并关闭引擎。',wraplength=890).pack(anchor='w')
    def drain():
        nonlocal latest, closing, busy, close_requested
        try:
            ok, action, result = tasks.get_nowait()
        except queue.Empty:
            window.after(100, drain)
            return
        latest = {'action':action,'success':ok,'result':result}
        busy = False
        results.delete('1.0','end'); results.insert('1.0',json.dumps(latest,ensure_ascii=False,indent=2))
        state.set('操作完成。' if ok else str(result))
        if ok and action == 'export':
            summary = f"已保存 {result['bytes']} 字节。"
            if result['fileIncomplete']:
                summary += f" 手机记录不完整，丢弃 {result['fileDropped']} 条。"
            if result['logError']:
                summary += f" 手机写入错误：{result['logError']}"
            state.set(summary)
        for button in buttons: button.configure(state='normal')
        if closing:
            closing = close_requested = False
            if ok:
                window.destroy()
                return
        elif close_requested:
            close()

    def close():
        nonlocal closing, close_requested
        if closing:
            return
        if busy:
            close_requested = True
            return
        if not client.needs_cleanup:
            window.destroy()
            return
        closing = True
        operate('close')

    window._dynamic_client = client
    window._dynamic_close = close
    window.protocol('WM_DELETE_WINDOW', close)
    return window

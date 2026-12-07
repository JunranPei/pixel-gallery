import Java from 'frida-java-bridge';
globalThis.Java = Java;

let hooks = [], events = [], sequence = 0, dropped = 0, taskId = null;
let output = null, outputPath = null, bytes = 0, limit = 1000, logLimit = 4 * 1024 * 1024;
let pendingLines = [], drainScheduled = false, logError = null, fileDropped = 0, fileIncomplete = false;
function flushQueued() {
  const lines = pendingLines; pendingLines = [];
  if (output !== null && lines.length) {
    try { output.write(lines.join('')); output.flush(); }
    catch (error) {
      fileDropped += lines.length; fileIncomplete = true; logError = String(error);
      try { output.close(); } catch (_) {} output = null;
    }
  }
}
function inJava(fn) {
  return new Promise((resolve, reject) => Java.perform(() => {
    try { resolve(fn()); } catch (error) { reject(error); }
  }));
}
function valueOf(value) {
  if (value === null || value === undefined) return null;
  if (typeof value !== 'object') return typeof value === 'string' ? value.slice(0, 4096) : value;
  const name = value.$className;
  if (name === 'java.lang.String' || /java.lang.(Boolean|Integer|Long|Float|Double|Short|Byte|Character)$/.test(name || ''))
    return String(value).slice(0, 4096);
  return { className: name || 'object', identity: name ? Java.use('java.lang.System').identityHashCode(value) : null };
}
function fieldsOf(object, names) {
  const result = {};
  for (const name of names || []) {
    try {
      let type = object.getClass(), field = null;
      while (type !== null) {
        try { field = type.getDeclaredField(name); break; } catch (_) { type = type.getSuperclass(); }
      }
      if (field === null) throw Error('Field not found');
      field.setAccessible(true);
      result[name] = valueOf(field.get(object));
    } catch (error) { result[name] = { error: String(error) }; }
  }
  return result;
}
function record(event) {
  event.sequence = ++sequence; event.taskId = taskId; event.pid = Process.id;
  event.wallMillis = Date.now(); event.thread = Process.getCurrentThreadId();
  if (events.length < limit) events.push(event); else dropped++;
  if (output !== null) {
    try {
      const line = JSON.stringify(event) + '\n';
      // UTF-8 can use at most four bytes per JS UTF-16 code unit.
      if (bytes + line.length * 4 <= logLimit && pendingLines.length < 256) {
        pendingLines.push(line); bytes += line.length * 4;
        if (!drainScheduled) {
          drainScheduled = true;
          setImmediate(() => { drainScheduled = false; flushQueued(); });
        }
      } else if (bytes + line.length * 4 > logLimit) {
        flushQueued(); if (output !== null) output.close(); output = null; fileDropped++; fileIncomplete = true;
      } else { fileDropped++; fileIncomplete = true; }
    } catch (error) {
      fileDropped++; fileIncomplete = true; logError = String(error);
      try { output.close(); } catch (_) {} output = null;
    }
  } else if (outputPath !== null) { fileDropped++; fileIncomplete = true; }
}
function remove() {
  for (const method of hooks) method.implementation = null;
  const count = hooks.length; hooks = [];
  flushQueued();
  if (output !== null) { output.flush(); output.close(); output = null; }
  return { removed: count, taskId, outputPath, dropped };
}
function targetsOf(spec) {
  if (!Array.isArray(spec.hooks) || spec.hooks.length === 0 || spec.hooks.length > 32) throw Error('Provide 1..32 hooks');
  if (spec.taskId && !/^[A-Za-z0-9_-]{1,80}$/.test(spec.taskId)) throw Error('Invalid taskId');
  if (spec.maxEvents !== undefined && (!Number.isInteger(spec.maxEvents) || spec.maxEvents < 1 || spec.maxEvents > 10000))
    throw Error('maxEvents must be an integer in 1..10000');
  const seen = new Set();
  return spec.hooks.map(item => {
    if (!item.className || !item.method || !Array.isArray(item.parameterTypes)) throw Error('Exact className, method and parameterTypes are required');
    for (const name of ['every', 'maxCalls']) if (item[name] !== undefined && (!Number.isInteger(item[name]) || item[name] < 1))
      throw Error(name + ' must be a positive integer');
    if (item.where !== undefined && !Array.isArray(item.where)) throw Error('where must be an array');
    for (const condition of item.where || []) {
      if (!Number.isInteger(condition.argument) || condition.argument < 0 || condition.argument >= item.parameterTypes.length)
        throw Error('Invalid argument index in where');
      if (condition.contains !== undefined && typeof condition.contains !== 'string') throw Error('contains must be a string');
    }
    const signature = JSON.stringify([item.className, item.method, item.parameterTypes]);
    if (seen.has(signature)) throw Error('Duplicate hook target');
    seen.add(signature);
    return { method: Java.use(item.className)[item.method].overload(...item.parameterTypes), item };
  });
}
rpc.exports = {
  capabilities() { return { pid: Process.id, arch: Process.arch, fridaVersion: Frida.version, java: Java.available,
    javaBridgeCompatibility: 'android16-cmc-759ab0c8',
    features: ['describe', 'inspect', 'static-fields', 'method-hooks', 'evaluate', 'bounded-events', 'file-recording'] }; },
  describe(className) { return inJava(() => {
    const type = Java.use(className).class;
    return { className, methods: Array.from(type.getDeclaredMethods(), m => String(m.toGenericString())),
      fields: Array.from(type.getDeclaredFields(), f => String(f.toGenericString())) };
  }); },
  inspect(spec) { return inJava(() => {
    if (!spec.className) throw Error('className is required');
    if (spec.limit !== undefined && (!Number.isInteger(spec.limit) || spec.limit < 1 || spec.limit > 100))
      throw Error('limit must be an integer in 1..100');
    const maximum = Math.min(100, Math.max(1, spec.limit || 10)), results = [];
    if (spec.staticFields) {
      const type = Java.use(spec.className).class, result = {};
      for (const name of spec.staticFields) {
        const field = type.getDeclaredField(name); field.setAccessible(true);
        const value = field.get(null);
        result[name] = { value: valueOf(value), fields: value === null ? {} : fieldsOf(value, spec.fields) };
      }
      return { className: spec.className, staticFields: result };
    }
    Java.choose(spec.className, {
      onMatch(object) { results.push({ value: valueOf(object), fields: fieldsOf(object, spec.fields) }); if (results.length >= maximum) return 'stop'; },
      onComplete() {}
    });
    return { className: spec.className, instances: results, limit: maximum };
  }); },
  validate(spec) { return inJava(() => ({ targets: targetsOf(spec).length })); },
  install(spec) { return inJava(() => {
    const targets = targetsOf(spec);
    const nextId = spec.taskId || 'task-' + Date.now();
    if (!/^[A-Za-z0-9_-]{1,80}$/.test(nextId)) throw Error('Invalid taskId');
    remove(); events = []; dropped = 0; sequence = 0; bytes = 0;
    taskId = nextId; logError = null; fileDropped = 0; fileIncomplete = false;
    limit = Math.min(10000, Math.max(1, spec.maxEvents || 1000));
    outputPath = null;
    if (spec.recordToFile) {
      const application = Java.use('android.app.ActivityThread').currentApplication();
      const directory = Java.use('java.io.File').$new(application.getFilesDir(), 'dynamic-diagnostics');
      if (!directory.isDirectory() && !directory.mkdirs()) throw Error('Cannot create diagnostic output directory');
      outputPath = directory.getAbsolutePath().toString() + '/' + taskId + '-' + Date.now() + '.jsonl';
      output = new File(outputPath, 'w');
    }
    try {
      for (const { method, item } of targets) {
        let calls = 0;
        method.implementation = function (...args) {
          const n = ++calls, sample = Math.max(1, item.every || 1);
          let event = null;
          if (n % sample === 0 && n <= (item.maxCalls || 10000)) {
            try {
              const values = args.map(valueOf);
              const matches = (item.where || []).every(condition => {
                const value = values[condition.argument];
                return (!Object.prototype.hasOwnProperty.call(condition, 'equals') || value === condition.equals) &&
                  (!Object.prototype.hasOwnProperty.call(condition, 'contains') || typeof value === 'string' && value.includes(condition.contains));
              });
              if (matches) {
                event = { kind: 'method', className: item.className, method: item.method,
                  arguments: values, before: fieldsOf(this, item.fields), argumentFields: {} };
                for (const index of Object.keys(item.argumentFields || {}))
                  event.argumentFields[index] = fieldsOf(args[Number(index)], item.argumentFields[index]);
                // Use the platform API, avoiding version-specific native StackVisitor layouts.
                if (item.backtrace) event.backtrace = Array.from(Java.use('java.lang.Thread').currentThread().getStackTrace(),
                  frame => ({ className: frame.getClassName().toString(), methodName: frame.getMethodName().toString(),
                    fileName: frame.getFileName()?.toString() || null, lineNumber: frame.getLineNumber() })).slice(0, 20);
              }
            } catch (error) { event = { kind: 'probe-error', error: String(error) }; }
          }
          let result;
          try { result = method.call(this, ...args); }
          catch (error) {
            if (event !== null) { try { event.exception = valueOf(error); record(event); } catch (_) {} }
            throw error;
          }
          if (event !== null) {
            try {
              event.result = valueOf(result); event.after = fieldsOf(this, item.fields);
              if (result !== null && result !== undefined) event.resultFields = fieldsOf(result, item.resultFields);
              record(event);
            } catch (_) {}
          }
          return result;
        };
        hooks.push(method);
      }
    } catch (error) { remove(); throw error; }
    return { taskId, installed: hooks.length, outputPath, pid: Process.id };
  }); },
  read() { flushQueued(); const result = { taskId, events, dropped, fileDropped, fileIncomplete, outputPath, logError }; events = []; return result; },
  exportlog() {
    if (outputPath === null) throw Error('The current task has no phone-side recording');
    flushQueued();
    return { taskId, content: File.readAllText(outputPath), fileDropped, fileIncomplete, logError };
  },
  remove() { return inJava(remove); },
  readlog(path) { return inJava(() => {
    const base = Java.use('android.app.ActivityThread').currentApplication().getFilesDir().getAbsolutePath().toString() + '/dynamic-diagnostics/';
    if (!path.startsWith(base) || path.slice(base.length).includes('/') || path.slice(base.length).includes('..')) throw Error('Invalid log path');
    return File.readAllText(path);
  }); },
  evaluate(name, source) { return inJava(() => Script.evaluate(name, source)); }
};

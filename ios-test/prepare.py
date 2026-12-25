# Eklentinin sadece teste ozel bir kopyasini hazirlar: localhost'ta acilir, yerel sunucuya kendisi baglanir.
import json, shutil, pathlib
root = pathlib.Path(__file__).resolve().parent.parent
out = root / 'build' / 'ext'
shutil.rmtree(out, ignore_errors=True)
shutil.copytree(root / 'extension', out)
m = json.loads((out / 'manifest.json').read_text('utf-8'))
m['content_scripts'][1]['matches'].append('http://localhost/*')
m['content_scripts'][0]['matches'].append('http://localhost/*')
m.pop('browser_specific_settings', None)
(out / 'manifest.json').write_text(json.dumps(m, ensure_ascii=False, indent=2), 'utf-8')
p = out / 'content.js'
s = p.read_text('utf-8')
a = "  const get = (k, d) => (C['sw_' + k]"
assert s.count(a) == 1
s = s.replace(a, "  C = Object.assign({ sw_server: 'ws://localhost:8080', sw_room: 'test', sw_name: 'iPhone' }, C);\n" + a)
p.write_text(s, 'utf-8')
q = out / 'page.js'   # MAIN dunyasinda mi calisiyor? (Netflix icin sart)
q.write_text(q.read_text('utf-8') + '\nwindow.__swWorld = 1;\n', 'utf-8')
print('hazir:', out)

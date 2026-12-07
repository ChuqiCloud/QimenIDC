"""
@Author: 星禾
@Description: 执行生成的 noVNC 启动命令，防止 Python 再次解析 Shell 启动器。
@DateTime: 2026/10/19 17:39
"""

import configparser
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
import json
import os
from pathlib import Path
import shlex
import shutil
import subprocess
import sys
import tempfile
from threading import Thread
import time
import unittest
from urllib.error import HTTPError
from urllib.request import urlopen


AGENT_ROOT = Path(__file__).resolve().parents[1]
GIT_BASH = Path('C:/Program Files/Git/bin/bash.exe')
BASH = str(GIT_BASH) if GIT_BASH.is_file() else shutil.which('bash')


def shell_path(path):
    value = Path(path).as_posix()
    if os.name == 'nt' and len(value) > 2 and value[1:3] == ':/':
        return '/' + value[0].lower() + value[2:]
    return value


@unittest.skipUnless(BASH, '需要 Bash 生成真实部署单位文件')
class NovncStartupTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory(prefix='qagent-novnc-startup-')
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        self.novnc = self.root / 'software/noVNC'
        self.webroot = self.novnc / 'webroot'
        self.websockify = self.novnc / 'utils/websockify'
        self.token_file = self.root / 'software/vnc'
        self.security_dir = self.root / 'etc/qimenidc'
        self.unit_dir = self.root / 'etc/systemd/system'
        self.unit_dir.mkdir(parents=True)
        self.dropin = self.unit_dir / 'noVNC.service.d/zzzz-qimenidc-start.conf'
        self.legacy_dropin = self.unit_dir / 'noVNC.service.d/override.conf'
        self.legacy_override = '[Service]\nExecStart=\nExecStart=python3 -m websockify --web /old/root 6080\nLimitNOFILE=4096\n'
        self.write(self.legacy_dropin, self.legacy_override)
        self.websockify.joinpath('websockify').mkdir(parents=True)
        for directory in ('app', 'core', 'vendor', 'docs', 'tests', '.git'):
            (self.novnc / directory).mkdir(parents=True, exist_ok=True)
        for filename in ('vnc.html', 'vnc_lite.html', 'README.md'):
            self.write(self.novnc / filename, '<!doctype html>fixture\n')
        self.write(self.novnc / '.git/config', '[remote "origin"]\n')
        self.write(self.novnc / 'docs/README.md', 'private checkout documentation\n')
        self.write(self.novnc / 'tests/test.py', 'private checkout test\n')

        # 归档中的 run 是 Shell；旧命令若仍交给 Python 执行，会真实触发 SyntaxError。
        self.write(self.websockify / 'run', '''#!/usr/bin/env sh
set -e
cd "$(dirname "$0")"
exec python3 -m websockify "$@"
''')
        self.write(self.websockify / 'websockify/__init__.py', '')
        # 用无网络的模块入口验证实际 argv/cwd，并加载 QAgent 的真实过期 token 插件。
        self.write(self.websockify / 'websockify/__main__.py', '''import argparse
import json
import os
import sys
from service.VncTokenPlugin import ExpiringTokenFile

parser = argparse.ArgumentParser(description="isolated websockify startup")
parser.add_argument("--web", required=True)
parser.add_argument("--file-only", action="store_true")
parser.add_argument("--token-plugin", required=True)
parser.add_argument("--token-source", required=True)
parser.add_argument("--cert", required=True)
parser.add_argument("--key", required=True)
parser.add_argument("--ssl-only", action="store_true")
parser.add_argument("port", type=int)
options = parser.parse_args()
plugin = ExpiringTokenFile(options.token_source)
print(json.dumps({"argv": sys.argv[1:], "cwd": os.getcwd(),
                  "plugin": options.token_plugin,
                  "target": plugin.lookup("startup-token")}))
''')
        self.write(self.token_file, 'startup-token: 127.0.0.1:59001\n')
        self.write(Path(str(self.token_file) + '.expires.json'), json.dumps({
            'version': 1,
            'tokens': {'startup-token': {
                'target': '127.0.0.1:59001', 'expires_at': time.time() + 300,
            }},
        }))

        # 只重定向 systemd 输出目录，生成命令及所有安全参数均执行真实脚本。
        security_script = self.root / 'security.sh'
        source = AGENT_ROOT.joinpath('security.sh').read_text(encoding='utf-8')
        source = source.replace('/etc/systemd/system', shell_path(self.unit_dir))
        self.write(security_script, source)
        self.write(self.root / 'python-runtime.sh',
                   AGENT_ROOT.joinpath('python-runtime.sh').read_text(encoding='utf-8'))
        script = 'set -euo pipefail\nsource ' + shlex.quote(shell_path(security_script)) + '\n'
        # 测试机没有节点专用 Python，只隔离运行时选择，保留真实单位文件生成。
        script += 'qagent_require_python() { QAGENT_PYTHON=/home/software/qagent-python/bin/python3.10; }\n'
        # Git Bash test hosts do not provide Linux ownership metadata or install.
        script += 'install() { mkdir -p -- "${!#}"; }\n'
        script += 'chown() { :; }\n'
        # Materialize symlinked allowlist assets for Windows test hosts.
        script += 'ln() { cp -a -- "$(dirname "$3")/$2" "$3"; }\n'
        for name, value in (
            ('QAGENT_HOME', AGENT_ROOT.as_posix()),
            ('NOVNC_HOME', self.novnc.as_posix()),
            ('SECURITY_DIR', self.security_dir.as_posix()),
            ('VNC_TOKEN_FILE', self.token_file.as_posix()),
            ('VNC_TOKEN_USER', 'qimenvnc'),
        ):
            script += name + '=' + shlex.quote(value) + '\n'
        self.generation_script = script
        generated = self.generate_unit()
        self.assertEqual(0, generated.returncode, generated.stdout + generated.stderr)
        unit = configparser.ConfigParser(interpolation=None)
        unit.read(self.unit_dir / 'noVNC.service', encoding='utf-8')
        self.service = unit['Service']

    def generate_unit(self, command='security_write_novnc_unit'):
        generated = subprocess.run(
            [BASH, '--noprofile', '--norc', '-c', self.generation_script + command + '\n'],
            cwd=self.root, capture_output=True, text=True, encoding='utf-8', timeout=30,
        )
        return generated

    @staticmethod
    def write(path, content):
        path.parent.mkdir(parents=True, exist_ok=True)
        with path.open('w', encoding='utf-8', newline='\n') as stream:
            stream.write(content)

    def run_generated_command(self, *extra_args):
        command = shlex.split(self.service['ExecStart'])
        self.assertEqual('/home/software/qagent-python/bin/python3.10', command[0])
        # 测试机可没有 Linux 的 Python 3.10，仅替换解释器，保留其余生成参数。
        command[0] = sys.executable
        environment = os.environ.copy()
        name, value = self.service['Environment'].split('=', 1)
        environment[name] = value
        return subprocess.run(
            command + list(extra_args), cwd=self.service['WorkingDirectory'],
            env=environment, capture_output=True, text=True, encoding='utf-8', timeout=30,
        )

    def test_generated_command_starts_module_despite_shell_launcher(self):
        result = self.run_generated_command('--help')

        self.assertEqual(0, result.returncode, result.stdout + result.stderr)
        self.assertIn('isolated websockify startup', result.stdout)
        self.assertNotIn('SyntaxError', result.stderr)
        self.assertEqual(self.websockify, Path(self.service['WorkingDirectory']))

    def test_generated_command_preserves_tls_and_loads_real_expiry_plugin(self):
        result = self.run_generated_command()

        self.assertEqual(0, result.returncode, result.stdout + result.stderr)
        started = json.loads(result.stdout)
        self.assertEqual([
            '--web', self.webroot.as_posix(),
            '--file-only',
            '--token-plugin', 'service.VncTokenPlugin.ExpiringTokenFile',
            '--token-source', self.token_file.as_posix(),
            '--cert', (self.security_dir / 'novnc/qimenidc-vnc.crt').as_posix(),
            '--key', (self.security_dir / 'novnc/qimenidc-vnc.key').as_posix(),
            '--ssl-only', '6080',
        ], started['argv'])
        self.assertEqual(self.websockify, Path(started['cwd']))
        self.assertEqual('service.VncTokenPlugin.ExpiringTokenFile', started['plugin'])
        self.assertEqual(['127.0.0.1', '59001'], started['target'])

    def test_static_root_shows_landing_page_and_git_checkout_paths_are_not_exposed(self):
        exposed_entries = {path.name for path in self.webroot.iterdir()}
        self.assertEqual({'app', 'core', 'vendor', 'vnc.html', 'vnc_lite.html', 'index.html'}, exposed_entries)
        self.assertFalse((self.webroot / '.git').exists())
        self.assertFalse((self.webroot / 'docs').exists())
        self.assertFalse((self.webroot / 'tests').exists())
        self.assertIn('management platform', (self.webroot / 'index.html').read_text(encoding='utf-8'))
        self.assertTrue((self.webroot / 'vnc.html').is_file())

        handler = partial(SimpleHTTPRequestHandler, directory=str(self.webroot))
        server = ThreadingHTTPServer(('127.0.0.1', 0), handler)
        thread = Thread(target=server.serve_forever, daemon=True)
        thread.start()
        self.addCleanup(server.server_close)
        self.addCleanup(thread.join, 5)
        self.addCleanup(server.shutdown)
        origin = 'http://127.0.0.1:' + str(server.server_port)
        with urlopen(origin + '/') as response:
            body = response.read().decode('utf-8')
            self.assertEqual(200, response.status)
            self.assertIn('QimenIDC Remote Console', body)
            self.assertNotIn('http-equiv="refresh"', body)
            self.assertNotIn('Directory listing for /', body)
        for private_path in ('/.git/config', '/docs/README.md', '/tests/test.py', '/README.md'):
            with self.subTest(path=private_path), self.assertRaises(HTTPError) as failure:
                urlopen(origin + private_path)
            self.assertEqual(404, failure.exception.code)

    def test_unexpected_existing_webroot_entries_are_rejected_before_unit_is_replaced(self):
        unit_path = self.unit_dir / 'noVNC.service'
        original = unit_path.read_bytes()
        self.write(self.webroot / '.git/config', 'must never be served\n')
        # 函数在 if/|| 中执行时 Bash 会抑制 errexit，仍必须显式返回失败。
        result = self.generate_unit('if security_write_novnc_unit; then exit 0; else exit 1; fi')
        self.assertNotEqual(0, result.returncode)
        self.assertIn('unexpected entry in noVNC web root', result.stderr)
        self.assertEqual(original, unit_path.read_bytes())

    def test_webroot_creation_failure_cannot_generate_a_successful_unit(self):
        unit_path = self.unit_dir / 'noVNC.service'
        original = unit_path.read_bytes()
        result = self.generate_unit('install() { return 92; }; '
                                    'if security_write_novnc_unit; then exit 0; else exit 1; fi')
        self.assertNotEqual(0, result.returncode)
        self.assertEqual(original, unit_path.read_bytes())

    def test_managed_start_command_overrides_legacy_dropin_without_deleting_settings(self):
        dropin = self.dropin.read_text(encoding='utf-8')
        self.assertIn('[Service]\nExecStart=\nExecStart=' + self.service['ExecStart'], dropin)
        self.assertEqual(self.legacy_override, self.legacy_dropin.read_text(encoding='utf-8'))
        self.assertGreater(self.dropin.name, self.legacy_dropin.name)
        self.assertIn('--web ' + self.webroot.as_posix() + ' --file-only', dropin)

    def test_generated_service_keeps_low_privileges_and_read_only_sandbox(self):
        expected = {
            'Type': 'simple',
            'User': 'qimenvnc',
            'Group': 'qimenvnc',
            'Restart': 'on-failure',
            'UMask': '0077',
            'NoNewPrivileges': 'true',
            'CapabilityBoundingSet': '',
            'ProtectSystem': 'strict',
            'ProtectHome': 'read-only',
            'PrivateTmp': 'true',
            'PrivateDevices': 'true',
            'ProtectKernelTunables': 'true',
            'ProtectKernelModules': 'true',
            'ProtectControlGroups': 'true',
            'RestrictSUIDSGID': 'true',
            'RestrictAddressFamilies': 'AF_INET AF_INET6 AF_UNIX',
        }
        for name, value in expected.items():
            with self.subTest(setting=name):
                self.assertEqual(value, self.service[name])


if __name__ == '__main__':
    unittest.main()

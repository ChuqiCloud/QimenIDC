"""
@Author: 星禾
@Description: 验证 noVNC 本机 HTTP 自检能发现旧站点根目录、重定向及文件泄露。
@DateTime: 2026/12/7
"""

from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import io
from threading import Thread
import unittest
from unittest.mock import patch
from urllib.error import URLError

from Controlled.service import NovncWebrootCheck as check


class NovncWebrootCheckTest(unittest.TestCase):
    def setUp(self):
        self.routes = {
            '/': (200, b'<title>QimenIDC Remote Console</title>'),
            '/vnc.html': (200, b'<html>noVNC client</html>'),
            **{path: (404, b'not found') for path in check.PRIVATE_PATHS},
        }
        self.requested = []
        routes = self.routes
        requested = self.requested

        class Handler(BaseHTTPRequestHandler):
            def do_GET(self):
                requested.append(self.path)
                status, body = routes.get(self.path, (404, b'not found'))
                self.send_response(status)
                self.send_header('Content-Length', str(len(body)))
                if status == 302:
                    self.send_header('Location', '/vnc.html')
                self.end_headers()
                try:
                    self.wfile.write(body)
                except (BrokenPipeError, ConnectionResetError):
                    pass

            def log_message(self, *args):
                pass

        self.server = ThreadingHTTPServer(('127.0.0.1', 0), Handler)
        self.thread = Thread(target=self.server.serve_forever, daemon=True)
        self.thread.start()
        self.origin = 'http://127.0.0.1:%d' % self.server.server_port
        self.addCleanup(self.server.server_close)
        self.addCleanup(self.thread.join, 5)
        self.addCleanup(self.server.shutdown)

    def test_restricted_site_and_vnc_page_pass(self):
        # 403 和 404 都可证明目录及源码没有被当前 HTTP 服务公开。
        self.routes['/app/'] = (403, b'forbidden')
        check.verify_webroot(self.origin)
        self.assertEqual(['/', '/vnc.html', *check.PRIVATE_PATHS], self.requested)

    def test_old_webroot_is_detected_even_when_new_subdirectory_exists(self):
        self.routes['/'] = (200, b'<title>Directory listing for /</title>')
        self.routes['/webroot/'] = (200, check.PAGE_MARKER)
        with self.assertRaisesRegex(check.WebrootCheckError, 'path=/, status=200'):
            check.verify_webroot(self.origin)
        self.assertEqual(['/'], self.requested)

    def test_private_file_failure_does_not_print_its_content(self):
        self.routes['/.git/config'] = (200, b'PRIVATE-CREDENTIAL-FIXTURE')
        with self.assertRaises(check.WebrootCheckError) as failure:
            check.verify_webroot(self.origin)
        self.assertIn('path=/.git/config, status=200', str(failure.exception))
        self.assertNotIn('PRIVATE-CREDENTIAL-FIXTURE', str(failure.exception))

    def test_allowed_asset_directory_cannot_list_files(self):
        self.routes['/core/'] = (200, b'Directory listing for /core/')
        with self.assertRaisesRegex(check.WebrootCheckError, 'path=/core/, status=200'):
            check.verify_webroot(self.origin)

    def test_missing_vnc_client_is_detected(self):
        self.routes['/vnc.html'] = (404, b'not found')
        with self.assertRaisesRegex(check.WebrootCheckError, 'path=/vnc.html, status=404'):
            check.verify_webroot(self.origin)

    def test_redirect_is_not_followed(self):
        self.routes['/'] = (302, b'')
        with self.assertRaisesRegex(check.WebrootCheckError, 'path=/, status=302'):
            check.verify_webroot(self.origin)
        self.assertEqual(['/'], self.requested)

    def test_oversized_root_page_is_rejected(self):
        self.routes['/'] = (200, check.PAGE_MARKER + b'x' * check.MAX_PAGE_BYTES)
        with self.assertRaisesRegex(check.WebrootCheckError, 'page too large'):
            check.verify_webroot(self.origin)

    def test_non_loopback_and_decorated_origins_are_rejected(self):
        for origin in ('https://example.com:6080', 'https://192.0.2.1:6080',
                       'https://127.0.0.1:6080/webroot', 'https://127.0.0.1:6080?x=1',
                       'https://user:secret@127.0.0.1:6080'):
            with self.subTest(origin=origin), self.assertRaises(ValueError):
                check.verify_webroot(origin)
        self.assertEqual([], self.requested)

    def test_network_failure_does_not_include_exception_secret(self):
        with patch.object(check, 'build_opener') as factory:
            factory.return_value.open.side_effect = URLError('PRIVATE-CONNECTION-DETAIL')
            with self.assertRaisesRegex(check.WebrootCheckError, 'path=/, error=URLError') as failure:
                check.verify_webroot(self.origin)
        self.assertNotIn('PRIVATE-CONNECTION-DETAIL', str(failure.exception))

    def test_cli_uses_fixed_origin_and_returns_failure_status(self):
        with patch.object(check.sys, 'argv', ['NovncWebrootCheck.py']), \
                patch.object(check, 'verify_webroot', side_effect=check.WebrootCheckError('path=/, status=500')) as verify, \
                patch.object(check.sys, 'stderr', io.StringIO()) as stderr:
            self.assertEqual(1, check.main())
            verify.assert_called_once_with()
            self.assertIn('path=/, status=500', stderr.getvalue())
        with patch.object(check.sys, 'argv', ['NovncWebrootCheck.py', 'https://external.example:6080']), \
                patch.object(check, 'verify_webroot') as verify, \
                patch.object(check.sys, 'stderr', io.StringIO()):
            self.assertEqual(2, check.main())
            verify.assert_not_called()


if __name__ == '__main__':
    unittest.main()

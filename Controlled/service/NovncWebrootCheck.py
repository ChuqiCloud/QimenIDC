"""
@Author: 星禾
@Description: 检查本机 noVNC 实际 HTTP 路由，避免服务运行但仍暴露源码目录。
@DateTime: 2026/12/7
"""

from http.client import HTTPException
import ipaddress
import ssl
import sys
from urllib.error import HTTPError, URLError
from urllib.parse import urlsplit
from urllib.request import HTTPRedirectHandler, HTTPSHandler, ProxyHandler, build_opener


LOCAL_ORIGIN = 'https://127.0.0.1:6080'
PAGE_MARKER = b'QimenIDC Remote Console'
MAX_PAGE_BYTES = 64 * 1024
PRIVATE_PATHS = (
    '/.git/HEAD', '/.git/config', '/docs/', '/tests/',
    '/utils/websockify/run', '/start_novnc.sh', '/README.md',
    '/app/', '/core/', '/vendor/',
)


class WebrootCheckError(RuntimeError):
    """只包含路由及状态，不携带远端正文。"""


class _NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, request, response, code, message, headers, new_url):
        return None


def _local_origin(base_url):
    parsed = urlsplit(base_url)
    try:
        local = ipaddress.ip_address(parsed.hostname or '').is_loopback
        port = parsed.port
    except ValueError:
        local = False
        port = None
    if (not local or parsed.scheme not in ('http', 'https') or port is None
            or parsed.username is not None or parsed.password is not None
            or parsed.path not in ('', '/') or parsed.query or parsed.fragment):
        raise ValueError('noVNC webroot check only accepts a loopback HTTP(S) origin with a port')
    return base_url.rstrip('/')


def verify_webroot(base_url=LOCAL_ORIGIN, timeout=3):
    """验证运行中服务；HTTP 入口参数仅用于隔离的本机回归测试。"""
    origin = _local_origin(base_url)
    if timeout <= 0 or timeout > 3:
        raise ValueError('noVNC webroot check timeout must be greater than zero and at most 3 seconds')
    # 节点证书面向主控访问地址，不一定含 loopback SAN。仅本机检查跳过证书验证，
    # 同时禁用环境代理和重定向，禁止将该例外用于外部地址。
    opener = build_opener(
        ProxyHandler({}), _NoRedirect(),
        HTTPSHandler(context=ssl._create_unverified_context()),
    )
    for path in ('/', '/vnc.html') + PRIVATE_PATHS:
        status = None
        body = b''
        try:
            try:
                response = opener.open(origin + path, timeout=timeout)
            except HTTPError as error:
                response = error
            with response:
                status = response.getcode()
                # 不读取私有路径正文，错误信息也不能回显其中的配置或密钥。
                if path == '/' and status == 200:
                    body = response.read(MAX_PAGE_BYTES + 1)
        except (OSError, URLError, HTTPException) as error:
            raise WebrootCheckError(
                'noVNC HTTP check failed: path=%s, error=%s' % (path, type(error).__name__)
            ) from None
        if path in PRIVATE_PATHS:
            if status not in (403, 404):
                raise WebrootCheckError(
                    'noVNC private path is exposed: path=%s, status=%s' % (path, status)
                )
        elif status != 200:
            raise WebrootCheckError(
                'noVNC page check failed: path=%s, status=%s' % (path, status)
            )
        elif path == '/':
            if len(body) > MAX_PAGE_BYTES:
                raise WebrootCheckError('noVNC page check failed: path=/, status=200, page too large')
            if PAGE_MARKER not in body or b'Directory listing for' in body:
                raise WebrootCheckError(
                    'noVNC page check failed: path=/, status=200, restricted landing page missing'
                )


def main():
    if len(sys.argv) != 1:
        print('Usage: NovncWebrootCheck.py (checks local noVNC only)', file=sys.stderr)
        return 2
    try:
        verify_webroot()
    except (WebrootCheckError, ValueError) as error:
        print(str(error), file=sys.stderr)
        return 1
    print('noVNC HTTP webroot check passed; private paths and directory listings are blocked.')
    return 0


if __name__ == '__main__':
    sys.exit(main())

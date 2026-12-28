"""Codex 辅助编写。在后端主机交互配置三端共用的模型，不读取现有密钥。"""

import getpass
import ipaddress
import os
from pathlib import Path
import re
import tempfile
from urllib.parse import unquote, urlsplit
import warnings


LOCAL_URL = "http://127.0.0.1:18089/v1"
LOCAL_MODEL = "his-local"


class ConfigError(Exception):
    """仅携带可安全显示给用户的提示。"""


def valid_url(mode, value):
    if not re.fullmatch(r"[!-~]+", value) or any(c in value for c in "\\$?#"):
        return False
    try:
        url = urlsplit(value)
        host = url.hostname
        if not host or url.port == 0 or not re.fullmatch(
                r"(?:\[[a-fA-F0-9:.]+\]|[a-zA-Z0-9.-]+)(?::[0-9]+)?", url.netloc):
            return False
        if "/chat/completions" in unquote(url.path).lower() or re.search(
                r'%(?![0-9a-fA-F]{2})|[<>"{}|^\x60\[\]]', url.path):
            return False
    except ValueError:
        return False
    if mode == "local":
        return url.scheme in ("http", "https") and host in ("localhost", "127.0.0.1", "::1")
    host = host.removesuffix(".")
    if url.scheme != "https" or host == "localhost" or host.endswith(".localhost") or host.startswith("127."):
        return False
    try:
        address = ipaddress.ip_address(host)
    except ValueError:
        return not re.fullmatch(r"[0-9.]+", host) and all(
            re.fullmatch(r"[a-z0-9](?:[a-z0-9-]*[a-z0-9])?", part) for part in host.split("."))
    if address.version == 6 and address.ipv4_mapped:
        address = address.ipv4_mapped
    return not (address.is_loopback or address.is_unspecified)


def configure():
    mode = input("模式 local（默认本地）、cloud（云端）或 reset（恢复默认本地） > ").strip().lower() or "local"
    if mode == "reset":
        return "local", LOCAL_URL, "", LOCAL_MODEL
    if mode not in ("local", "cloud"):
        raise ConfigError("模式须为 local、cloud 或 reset。")
    local = mode == "local"
    url = (input(f"Base URL [{LOCAL_URL}] > ") or LOCAL_URL) if local else input("云端 HTTPS Base URL > ")
    if not valid_url(mode, url):
        raise ConfigError("请检查地址和模式。Base URL 不得包含凭据、查询参数、片段或 /chat/completions。")
    model = (input(f"模型名称 [{LOCAL_MODEL}] > ") or LOCAL_MODEL) if local else input("模型名称 > ")
    if not re.fullmatch(r"[!-~]{1,200}", model) or any(c in model for c in "\\$#"):
        raise ConfigError("模型名须为 1 至 200 个可见 ASCII 字符，不能包含空格、#、反斜杠或 $。")
    # getpass 在无法关闭回显时会退回明文输入，必须在读取前中止。
    with warnings.catch_warnings():
        warnings.simplefilter("error", getpass.GetPassWarning)
        key = getpass.getpass("API Key（本地可留空，输入不显示） > ")
    if (not local and not key) or not re.fullmatch(r"[!-~]{0,4096}", key) or "\\" in key or "$" in key:
        raise ConfigError("云端需填写 API Key。最多 4096 个可见 ASCII 字符，不能包含空格、反斜杠或 $。")
    return mode, url, key, model


def save(path, mode, url, key, model):
    path.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
    if path.parent.is_symlink() or path.is_symlink():
        raise OSError
    path.parent.chmod(0o700)
    # 同目录创建仅当前用户可读写的临时文件，写完再原子替换。
    temp = tempfile.NamedTemporaryFile(mode="w", encoding="ascii", dir=path.parent, delete=False)
    try:
        with temp:
            temp.write(f"his.ai.mode={mode}\nhis.ai.base-url={url}\nhis.ai.api-key={key}\nhis.ai.model={model}\n")
        os.replace(temp.name, path)
    finally:
        Path(temp.name).unlink(missing_ok=True)


def main():
    path = Path.home() / ".config" / "neu-his" / "model.properties"
    print(f"三端共用同一后端配置。密钥将以明文保存在本机用户文件 {path}，请勿分享。")
    try:
        if path.exists() and input("将覆盖现有配置及密钥，确认继续？[y/N] ").strip().lower() not in ("y", "yes"):
            print("已取消。")
            return 0
        save(path, *configure())
    except getpass.GetPassWarning:
        print("当前终端无法隐藏输入，已取消。请在交互式终端中运行。")
    except (EOFError, KeyboardInterrupt):
        print("\n已取消。")
    except ConfigError as error:
        print(error)
    except (OSError, UnicodeError):
        print("无法保存，请检查配置目录权限与文件类型。")
    else:
        print("配置已保存，请重启后端以供三端使用。")
        return 0
    return 1


if __name__ == "__main__":
    raise SystemExit(main())

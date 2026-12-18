"""Codex 辅助生成。运行中的 JAR 应返回模拟科室，且不得暴露其他资源。"""

from http.client import HTTPConnection, HTTPException
import json
import os
import time


# Spring Boot and these HTTP requests use the same port in both CI profiles.
PORT = int(os.getenv("SERVER_PORT", "8080"))
if not 1 <= PORT <= 65535:
    raise SystemExit("SERVER_PORT 必须是 1 到 65535 之间的端口号。")
EXPECTED = [
    {"id": 1, "name": "内科"},
    {"id": 2, "name": "外科"},
    {"id": 3, "name": "皮肤科"},
    {"id": 4, "name": "耳鼻喉科"},
    {"id": 5, "name": "眼科"},
    {"id": 6, "name": "口腔科"},
]


def get(path):
    connection = HTTPConnection("127.0.0.1", PORT, timeout=3)
    try:
        connection.request("GET", path)
        response = connection.getresponse()
        return response.status, response.read()
    finally:
        connection.close()


def verify():
    print(f"正在检查 127.0.0.1:{PORT} 上的服务。", flush=True)
    deadline = time.monotonic() + 60
    while time.monotonic() < deadline:
        try:
            status, body = get("/actuator/health")
            if status == 200 and json.loads(body) == {"status": "UP"}:
                break
        except (HTTPException, OSError):
            pass
        time.sleep(1)
    else:
        raise SystemExit(f"服务在 60 秒内未就绪，请检查 127.0.0.1:{PORT} 的启动日志。")

    # 启用 Redis 时覆盖写入和再次读取，检查 JSON 类型与顺序。
    for _ in range(2):
        status, body = get("/api/v1/departments")
        if status != 200 or json.loads(body) != EXPECTED:
            raise SystemExit(f"科室清单与模拟数据不符，HTTP {status}。")

    for path in ("/api/v1/patients", "/actuator/env"):
        status, _ = get(path)
        if status != 403:
            raise SystemExit(f"{path} 应拒绝访问，实际 HTTP {status}。")

    print("通过健康检查、两次科室查询及默认访问限制验证。")


if __name__ == "__main__":
    verify()

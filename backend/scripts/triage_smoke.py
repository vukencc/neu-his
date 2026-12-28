"""Codex 辅助实现。对后端当前配置的真实模型和独立教学库进行一次真实的模拟挂号。"""

import json
from http.client import HTTPConnection
from os import getenv

PORT = int(getenv("SERVER_PORT", "8080"))
PREFIX = "/api/v1/triage"


def require(condition, message):
    if not condition:
        raise SystemExit(message)


def request(method, path, token=None, payload=None, expected=200):
    connection = HTTPConnection("127.0.0.1", PORT, timeout=25)
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    try:
        body = None if payload is None else json.dumps(payload).encode()
        connection.request(method, PREFIX + path, body, headers)
        response = connection.getresponse()
        raw = response.read()
        require(response.status == expected, f"{path} 预期 HTTP {expected}，收到 {response.status}")
        return json.loads(raw) if raw else None
    finally:
        connection.close()


def select(token, state, path, **data):
    return request("POST", path, token, {"revision": state["revision"], **data})


def verify():
    start = request("POST", "/sessions", payload={})
    token = start["token"]
    state = start["state"]
    try:
        for answer in ("咳嗽", "3天", "没有"):
            require(state["phase"] == "ASKING" and state["question"], "缺少追问")
            state = select(token, state, "/messages", text=answer)
        require(state["phase"] == "RECOMMENDED" and state["recommended"] in state["departments"],
                "未返回可选的推荐科室")
        department = state["recommended"]["id"]
        state = select(token, state, "/departments/select", departmentId=department)
        require(state["phase"] == "CHOOSING" and state["slots"], "没有可选班次，请使用新的教学库")
        slot = state["slots"][0]
        require(slot["departmentId"] == department, "排班与科室不一致")
        state = select(token, state, "/slots/select", slotId=slot["id"])
        require(state["phase"] == "PENDING" and state["receipt"] is None, "确认前状态错误")
        data = {"revision": state["revision"], "confirmationId": state["confirmationId"], "confirmed": True}
        request("POST", "/confirm", token, {**data, "confirmed": False}, 409)
        require(request("GET", "/state", token) == state, "拒绝确认后状态改变")
        # 第二个会话独立读取库存，并验证不能跨会话提交。
        other = request("POST", "/sessions", payload={})["token"]
        try:
            request("POST", "/confirm", other, data, 409)
            check = select(other, {"revision": 0}, "/messages", text="咳嗽3天，没有其他不适")
            check = select(other, check, "/departments/select", departmentId=department)

            def remaining(result):
                return next((row["remaining"] for row in result["slots"] if row["id"] == slot["id"]), 0)

            before = remaining(check)
            require(before == slot["remaining"], "确认前已扣号或存在其他并发操作")
            booked = request("POST", "/confirm", token, data)
            require(booked["phase"] == "BOOKED" and booked["receipt"]["slotId"] == slot["id"],
                    "缺少有效回执")
            require(request("POST", "/confirm", token, data) == booked, "重复提交没有返回同一回执")
            require(request("GET", "/state", token) == booked, "无法找回已完成的回执")
            check = select(other, check, "/departments/select", departmentId=department)
            require(remaining(check) == before - 1, "重复提交后余号变化异常")
            print(f'四步联调通过，book_appointment 生成模拟回执 {booked["receipt"]["number"]}，'
                  f'余号 {before} → {remaining(check)}，重复确认及查询返回相同结果。')
        finally:
            request("DELETE", "/sessions/current", other, expected=204)
    finally:
        request("DELETE", "/sessions/current", token, expected=204)
    request("GET", "/state", token, expected=401)


if __name__ == "__main__":
    verify()

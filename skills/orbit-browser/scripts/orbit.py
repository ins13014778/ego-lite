#!/usr/bin/env python3
"""Orbit MCP. Python 3.9+, stdlib only. The phone and the CLI use the same port."""
import argparse
import base64
import http.client
import json
import os
import re
import sys
import itertools
from pathlib import Path

VERSION = "2025-11-25"
ids = itertools.count(1)


class OrbitError(Exception):
    pass


def exchange(envelope):
    token = os.environ.get("ORBIT_TOKEN", "")
    if not re.fullmatch("[A-Za-z0-9_-]{43}", token):
        raise OrbitError("Set ORBIT_TOKEN privately to the 43-character token copied from Orbit.")
    port = int(os.environ.get("ORBIT_PORT", "17890"))
    if not 1024 <= port <= 65535:
        raise OrbitError("ORBIT_PORT must be between 1024 and 65535")
    client = http.client.HTTPConnection("127.0.0.1", port, timeout=65)
    headers = {"Authorization": "Bearer " + token, "Content-Type": "application/json",
               "Accept": "application/json, text/event-stream"}
    if envelope.get("method") != "initialize":
        headers["MCP-Protocol-Version"] = VERSION
    try:
        payload = json.dumps(envelope, ensure_ascii=False).encode()
        if len(payload) > 32768:
            raise OrbitError("Message exceeds 32 KiB")
        client.request("POST", "/mcp", body=payload, headers=headers)
        resp = client.getresponse()
        body = resp.read(1200000)
        if resp.status == 202:
            return None
        if resp.status != 200:
            advice = " Check the pairing token." if resp.status == 401 else ""
            raise OrbitError(f"Orbit HTTP {resp.status}.{advice}")
        return json.loads(body)
    except OSError as exc:
        raise OrbitError(f"Orbit unavailable. Check MCP and adb forward tcp:{port} tcp:{port}") from exc
    finally:
        client.close()


def request(method, params):
    seq = next(ids)
    res = exchange({"jsonrpc": "2.0", "id": seq, "method": method, "params": params})
    if not res or res.get("id") != seq:
        raise OrbitError("Invalid MCP reply")
    if "error" in res:
        raise OrbitError(res["error"]["message"])
    return res["result"]


def init():
    server = request("initialize", {"protocolVersion": VERSION, "capabilities": {},
        "clientInfo": {"name": "orbit-cli", "version": "0.1.0"}})
    if server.get("serverInfo", {}).get("name") != "orbit-android":
        raise OrbitError("Unexpected MCP server")
    exchange({"jsonrpc": "2.0", "method": "notifications/initialized"})
    return server


def call(name, **args):
    result = request("tools/call", {"name": name, "arguments": args})
    item = result["content"][0]
    if item["type"] == "image":
        return item
    value = json.loads(item["text"])
    if result.get("isError"):
        raise OrbitError(value.get("error", "Tool failed"))
    return value


def stdio():
    for line in sys.stdin:
        msg = {}
        try:
            msg = json.loads(line)
            if not isinstance(msg, dict):
                raise OrbitError("Only JSON-RPC objects are supported")
            reply = exchange(msg)
        except (OrbitError, ValueError, http.client.HTTPException) as exc:
            if isinstance(msg, dict) and "method" in msg and "id" not in msg:
                continue
            reply = {"jsonrpc": "2.0", "id": msg.get("id") if isinstance(msg, dict) else None,
                     "error": {"code": -32001, "message": str(exc)}}
        if reply is not None:
            print(json.dumps(reply, ensure_ascii=False), flush=True)


def demo(space):
    ctx = {"space": space}
    tab = call("new_tab", url="https://orbit.invalid/demo", **ctx)
    ctx["tab"] = tab["tab"]
    try:
        call("wait", target="#name", timeout=20000, **ctx)
        snap = call("snapshot", **ctx)
        target = next(e["ref"] for e in snap["elements"] if e["name"] == "旅行目的地")
        call("fill", target=target, value="郑州", **ctx)
        call("select", target="#days", value="2", **ctx)
        call("click", target="#make", **ctx)
        call("wait", text="郑州 · 两天行程", **ctx)
        text = call("text", **ctx)["text"]
        if "已生成 · 郑州 · 两天行程" not in text:
            raise OrbitError("Unexpected demo result")
        return {"space": space, "verified": "已生成 · 郑州 · 两天行程"}
    finally:
        call("close", **ctx)


def main():
    p = argparse.ArgumentParser()
    p.add_argument("command", choices=["doctor", "tools", "call", "stdio", "demo"])
    p.add_argument("name", nargs="?")
    p.add_argument("arguments", nargs="?", default="{}", help="JSON object or - for stdin")
    p.add_argument("--space", type=int, choices=[1, 2, 3], default=1)
    p.add_argument("--out", help="new file for a screenshot")
    ns = p.parse_args()
    if ns.command == "stdio":
        return stdio()
    server = init()
    if ns.command == "doctor":
        output = dict(server=server["serverInfo"], tools=len(request("tools/list", {})["tools"]),
                      state=call("status", space=ns.space))
    elif ns.command == "tools":
        output = request("tools/list", {})
    elif ns.command == "demo":
        output = demo(ns.space)
    else:
        if not ns.name:
            p.error("call needs a tool name")
        args = json.loads(sys.stdin.read() if ns.arguments == "-" else ns.arguments)
        if not isinstance(args, dict):
            p.error("arguments must be a JSON object")
        args.setdefault("space", ns.space)
        if ns.name == "screenshot" and not ns.out:
            p.error("screenshot requires --out your-file.jpg")
        output = call(ns.name, **args)
        if ns.name == "screenshot":
            data = base64.b64decode(output["data"], validate=True)
            with Path(ns.out).open("xb") as stream:
                stream.write(data)
            output = {"saved": ns.out, "bytes": len(data)}
    print(json.dumps(output, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    try:
        main()
    except (OrbitError, ValueError, KeyError, StopIteration, OSError, http.client.HTTPException) as error:
        print("Orbit:", str(error) or "unexpected response", file=sys.stderr)
        sys.exit(1)

"""Run on a paired test device with Python's mcp 1.x SDK. No account or external website is needed."""
import asyncio
import base64
import json
import os
import httpx
from mcp import ClientSession
from mcp.client.streamable_http import streamable_http_client

TOKEN = os.environ['ORBIT_TOKEN']
url = 'http://127.0.0.1:' + os.getenv('ORBIT_PORT', '17890') + '/mcp'


async def main():
    async with httpx.AsyncClient(timeout=70, trust_env=False) as client:
        init = dict(jsonrpc="2.0", method="ping", id=1)
        assert (await client.post(url, json=init)).status_code == 401
        client.headers.update(Authorization="Bearer " + TOKEN)
        assert (await client.post(url, headers={"Origin": "https://example.org"}, json=init)).status_code == 403
        assert (await client.get(url)).status_code == 405
        assert (await client.post(url, headers={"MCP-Protocol-Version": "bad"}, json=init)).status_code == 400
        assert (await client.post(url, json=init)).json()["result"] == {}
        print("Authentication, origin, version, GET, ping verified", flush=True)
        async with streamable_http_client(url, http_client=client) as (read, write, _):
            async with ClientSession(read, write) as session:
                server = await session.initialize()
                assert server.serverInfo.name == "orbit-android"
                tools = (await session.list_tools()).tools
                print("Python MCP protocol", server.protocolVersion, len(tools), "tools", flush=True)
                assert len(tools) >= 26

                async def call(name, **kw):
                    r = await session.call_tool(name, dict(space=1, **kw))
                    assert not r.isError, r.content[0].text
                    if name == 'screenshot':
                        return base64.b64decode(r.content[0].data)
                    return json.loads(r.content[0].text)

                state = await call("status")
                assert not state["paused"]
                original = state['active']
                assert (await session.call_tool("status", {"space": 4})).isError
                tab = (await call("new_tab", url="https://orbit.invalid/demo"))["tab"]
                try:
                    assert (await call("status"))["active"] == original
                    await call("wait", tab=tab, target="#days", timeout=20000)
                    snap = await call("snapshot", tab=tab)
                    ref = next(x["ref"] for x in snap["elements"] if x["name"] == "旅行目的地")
                    await call("fill", tab=tab, target=ref, value="开封")
                    await call("select", tab=tab, target="#days", value="2")
                    await call("click", tab=tab, target="#make")
                    await call("wait", tab=tab, text="已生成 · 开封 · 两天行程")
                    assert "开封" in (await call("text", tab=tab))["text"]
                    data = await call("screenshot", tab=tab)
                    assert data.startswith(b'\xff\xd8') and len(data)>3000
                    await call("navigate", tab=tab, url="https://orbit.invalid/")
                    await call("wait", tab=tab, text="常用网站")
                    assert (await session.call_tool("fill", {"tab":tab,"target":ref,"value":"bad"})).isError
                    assert (await session.call_tool("navigate", {"tab":tab,"url":"file:///test"})).isError
                    print("Background tab, refs, forms, JPEG, stale refs, URL filtering verified")
                finally:
                    await call("close", tab=tab)


if __name__ == '__main__':
    asyncio.run(main())

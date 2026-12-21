"""Pair a local Orbit client over USB. Makes one temporary port forward and removes it when finished."""
import getpass
import os
from pathlib import Path
import subprocess
import sys

def main():
    script = Path(__file__).resolve().parents[1] / "skills" / "orbit-browser" / "scripts" / "orbit.py"
    if not script.exists():
        raise RuntimeError("Keep android/ and skills/ together.")
    port = int(os.getenv("ORBIT_PORT", "17890"))
    if not 1024 <= port <= 65535:
        raise ValueError("Invalid port")
    addr = "tcp:" + str(port)
    print("请用 USB 连接已授权的手机，在 Orbit 中打开 MCP，点「复制访问令牌」。")
    subprocess.run(["adb", "forward", "--no-rebind", addr, addr], check=True)
    try:
        env = dict(os.environ, ORBIT_TOKEN=getpass.getpass("输入令牌（不会显示或保存） ").strip())
        subprocess.run([sys.executable, str(script), "doctor"], check=True, env=env)
        if input("在「工作」空间运行本地填写演示？[y/N] ").strip().lower() == "y":
            subprocess.run([sys.executable, str(script), "demo", "--space", "2"], check=True, env=env)
        print("验证完成。连接自己的 MCP 客户端时，按说明重新建立转发。")
    finally:
        subprocess.run(["adb", "forward", "--remove", addr], check=False)

if __name__ == "__main__":
    try:
        main()
    except (ValueError, OSError, RuntimeError, subprocess.CalledProcessError) as exc:
        sys.exit("请检查平台工具、已授权设备和端口。 " + str(exc))

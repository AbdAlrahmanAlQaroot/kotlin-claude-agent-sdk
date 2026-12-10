#!/usr/bin/env python3
import json, os, sys

scenario = os.environ.get("FAKE_SCENARIO", "basic")
hooks = None
counter = 0


def emit(obj):
    sys.stdout.write(json.dumps(obj) + "\n")
    sys.stdout.flush()


def read():
    line = sys.stdin.readline()
    if not line:
        return None
    return json.loads(line)


def read_response(request_id):
    while True:
        msg = read()
        if msg is None:
            sys.exit(0)
        if msg.get("type") == "control_response" and msg["response"].get("request_id") == request_id:
            return msg["response"]


def cli_request(request):
    global counter
    counter += 1
    rid = "cli_%d" % counter
    emit({"type": "control_request", "request_id": rid, "request": request})
    return read_response(rid)


def assistant(text):
    emit({"type": "assistant", "session_id": "s1", "uuid": "u-a",
          "message": {"id": "m1", "model": "fake-model", "stop_reason": "end_turn",
                      "content": [{"type": "text", "text": text}],
                      "usage": {"input_tokens": 1, "output_tokens": 2}}})


def result(text="done"):
    emit({"type": "result", "subtype": "success", "duration_ms": 5, "duration_api_ms": 3,
          "is_error": False, "num_turns": 1, "session_id": "s1", "total_cost_usd": 0.001,
          "result": text, "uuid": "u-r"})


def on_user(msg):
    content = msg["message"]["content"]
    if scenario == "permission":
        resp = cli_request({"subtype": "can_use_tool", "tool_name": "Bash",
                            "input": {"command": "ls"}, "tool_use_id": "tu1"})
        assistant("perm:" + json.dumps(resp["response"], sort_keys=True))
    elif scenario == "hook":
        callback_id = hooks["PreToolUse"][0]["hookCallbackIds"][0]
        resp = cli_request({"subtype": "hook_callback", "callback_id": callback_id,
                            "input": {"hook_event_name": "PreToolUse", "tool_name": "Bash"},
                            "tool_use_id": "tu2"})
        assistant("hook:" + json.dumps(resp["response"], sort_keys=True))
    elif scenario == "mcp":
        out = []
        for m in [
            {"jsonrpc": "2.0", "id": 1, "method": "initialize", "params": {"protocolVersion": "2024-11-05"}},
            {"jsonrpc": "2.0", "id": 2, "method": "tools/list"},
            {"jsonrpc": "2.0", "id": 3, "method": "tools/call", "params": {"name": "add", "arguments": {"a": 2, "b": 3}}},
            {"jsonrpc": "2.0", "id": 4, "method": "tools/call", "params": {"name": "boom", "arguments": {}}},
            {"jsonrpc": "2.0", "method": "notifications/initialized"},
        ]:
            resp = cli_request({"subtype": "mcp_message", "server_name": "calc", "message": m})
            out.append(resp["response"]["mcp_response"])
        assistant("mcp:" + json.dumps(out, sort_keys=True))
    elif scenario == "crash":
        sys.stderr.write("boom\n")
        sys.stderr.flush()
        sys.exit(3)
    else:
        assistant("echo:" + str(content))
    result()


while True:
    msg = read()
    if msg is None:
        break
    t = msg.get("type")
    if t == "control_request":
        req = msg["request"]
        sub = req["subtype"]
        if sub == "initialize":
            hooks = req.get("hooks")
            emit({"type": "system", "subtype": "init", "session_id": "s1", "argv": sys.argv[1:]})
            emit({"type": "control_response", "response": {"subtype": "success", "request_id": msg["request_id"], "response": {"commands": [], "init": True, "hooks_seen": hooks is not None}}})
        else:
            emit({"type": "control_response", "response": {"subtype": "success", "request_id": msg["request_id"], "response": {}}})
            assistant("control:%s:%s" % (sub, req.get("mode", req.get("model", ""))))
    elif t == "user":
        on_user(msg)

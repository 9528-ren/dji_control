"""Qwen task preview for the existing PSDK voice stages."""
import json
import os
import re
import threading
from pathlib import Path
from legacy_status_guard import readonly_status_query
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.error import HTTPError
from urllib.request import Request, urlopen

ROUTE = "/api/ai/plan"
ACTIONS = frozenset(("PREPARE", "ASCEND", "DEPART", "STATUS"))
DIRECT_STAGES = {
    "准备": "PREPARE",
    "上升": "ASCEND",
    "出发": "DEPART",
    "查询状态": "STATUS",
}
WEB_STAGES = {
    "云台回中": "RECENTER", "回中": "RECENTER", "回中云台": "RECENTER", "云台摆正": "RECENTER",
    "查询当前语音飞行状态": "STATUS",
    "云台上仰": "PITCH_UP", "上仰": "PITCH_UP",
    "云台下俯": "PITCH_DOWN", "下俯": "PITCH_DOWN",
    "前队形": "FORM_FRONT", "前后编队": "FORM_FRONT",
    "竖队形": "FORM_VERTICAL", "上下编队": "FORM_VERTICAL",
    "回原点": "FORM_ORIGIN",
    "预览编排": "CH_PREVIEW", "预览航迹": "CH_PREVIEW",
    "喂入各机航迹": "CH_FEED", "喂入航迹": "CH_FEED",
    "执行编排": "CH_EXEC", "执行航迹编排": "CH_EXEC",
    "中止编排": "CH_ABORT", "停止编排": "CH_ABORT",
}
WEB_ACTIONS = ACTIONS | frozenset(WEB_STAGES.values())
MAX_STEPS = 6
MAX_INPUT_CHARS = 2000
MAX_INPUT_BYTES = 24 * 1024
MODEL_SLOT = threading.BoundedSemaphore(1)
AI_CONFIG = Path(__file__).with_name("ai_config.json")
UNSUPPORTED_PARAMETERS = re.compile(
    r"(?:[0-9０-９零〇一二两三四五六七八九十百半]+(?:[.．点][0-9０-９零〇一二两三四五六七八九]+)?)"
    r"\s*(?:米|厘米|公里|度|秒|分钟|号机|m\b|km\b|cm\b|°)"
    r"|如果|否则|直到|循环|经纬度|经度|纬度",
    re.IGNORECASE,
)

PROMPT = """把用户的口令转换为 JSON，只输出 steps 数组，例如 {"steps":["PREPARE","ASCEND"]}。
准备=PREPARE，按预设上升=ASCEND，飞往预设目标或出发=DEPART，查询状态=STATUS。
按照用户要求的顺序给出最多六步，不补步骤，不添加其他字段。
先准备，再按预设上升，最后查询状态 → {"steps":["PREPARE","ASCEND","STATUS"]}
先准备再上升，随后出发 → {"steps":["PREPARE","ASCEND","DEPART"]}
按预设出发 → {"steps":["DEPART"]}
不要上升，只查进度 → {"steps":["STATUS"]}
飞去二号航点 → {"steps":[]}
准备一下，然后升到四米 → {"steps":[]}
若有不支持的要求或语意不明确，整个 steps 返回空数组。距离、坐标、任意航点、具体高度、飞行器编号、条件和循环均不支持。"""

def web_prompt():
    pairs = "、".join(f"{label}={stage}" for label, stage in WEB_STAGES.items())
    return (
        PROMPT + "\n网页还支持这些动作：" + pairs
        + "。云台上仰、下俯各执行一次载荷预设步长；云台回中是 RECENTER，飞机回原点是 FORM_ORIGIN。"
        + "编排动作使用操作者在编排面板填写的航迹，口令不能生成或替换航点。"
        + '\n先云台回中，再预览编排 → {"steps":["RECENTER","CH_PREVIEW"]}'
        + '\n先喂入航迹，然后执行编排 → {"steps":["CH_FEED","CH_EXEC"]}'
    )


def explicit_steps(text, is_web):
    words = {**DIRECT_STAGES, **WEB_STAGES} if is_web else DIRECT_STAGES
    exact = text.strip().rstrip("。！!")
    if exact in words:
        return [words[exact]]
    if is_web:
        parts = re.split(r"[，,；;。]+|然后|接着|再|最后", exact)
        parts = [re.sub(r"^(?:请先|请|先)", "", part.strip()) for part in parts if part.strip()]
        if 1 <= len(parts) <= MAX_STEPS and all(part in words for part in parts):
            return [words[part] for part in parts]
    return []


class PlanError(Exception):
    def __init__(self, status, detail):
        self.status = status
        self.detail = detail


def compact_prompt(is_web):
    actions = "准备 PREPARE、按预设上升 ASCEND、出发 DEPART、查询状态 STATUS"
    if is_web:
        actions += ("、云台回中 RECENTER、上仰 PITCH_UP、下俯 PITCH_DOWN、前队形 FORM_FRONT、"
                    "竖队形 FORM_VERTICAL、回原点 FORM_ORIGIN、预览编排 CH_PREVIEW、喂入航迹 CH_FEED、"
                    "执行编排 CH_EXEC、中止编排 CH_ABORT")
    return ('将口令转为 {"steps":[]}，按原顺序填动作代码，最多六步。否定或未要求的动作不添加。'
            '无法执行或不明确时返回空数组。' + actions)


BOX_INTENTS = ("search_box_photo", "unclear")
FORMATION_INTENTS = ("formation", "unclear")
BOX_PROMPT = """判断中文口令是否明确要求沿方向寻找箱子，并在找到以后拍照。
只输出 {"intent":"search_box_photo"} 或 {"intent":"unclear"}。
同义词、口语和分句顺序不同也可，方向和机号可省略，界面会核对。
需要同时表达搜索箱子和找到才拍照。拒绝否定、改正、多任务混合、录像、其他目标、立刻拍照或与搜索无关的拍照。
例：帮我沿着东偏南扫一趟，有纸箱就给我留张照片 → {"intent":"search_box_photo"}
例：四号机，到前面看看有没有纸箱，发现了就留个影 → {"intent":"search_box_photo"}
例：先给箱子拍照，再往东找下一个箱子 → {"intent":"unclear"}
例：东南方向找箱子，先别拍照 → {"intent":"unclear"}
例：箱子找到了吗？ → {"intent":"unclear"}"""

FORMATION_PROMPT = """理解中文队形口令，只提取中心机号和队形类型，不计算航迹、不发控制指令。
只输出 JSON：明确时 {"intent":"formation","center":2,"shape":"front_back"}；不明确时 {"intent":"unclear","center":0,"shape":"unclear"}。
center 必须是明确说出的 1、2、3、4 号机；shape 只能是 front_back（前后、前后队形）或 vertical（上下、垂直队形）。
支持同义表达、语序变化、口语填充词；不能确定中心机或队形时返回 unclear。混合了其他飞行动作、多个互相冲突的中心机或否定/改正口令时返回 unclear。
例：以二号机为中心，排成前后队形 → {"intent":"formation","center":2,"shape":"front_back"}
例：让三号机居中，其他飞机在它前后排开 → {"intent":"formation","center":3,"shape":"front_back"}
例：以1号机作参考排个上下队列 → {"intent":"formation","center":1,"shape":"vertical"}
例：把飞机排成前后队形 → {"intent":"unclear","center":0,"shape":"unclear"}
例：以2号机为中心前后队形，然后起飞 → {"intent":"unclear","center":0,"shape":"unclear"}"""


def model_json(text, endpoint, model, key, prompt, schema, *, max_tokens, timeout):
    headers = {"Content-Type": "application/json"}
    if key:
        headers["Authorization"] = "Bearer " + key
    payload = {
        "model": model,
        "messages": [
            {"role": "system", "content": prompt},
            {"role": "user", "content": text + "\n/no_think"},
        ],
        "temperature": 0,
        "seed": 1147,
        "max_tokens": max_tokens,
        "stream": False,
        "response_format": {
            "type": "json_object",
            "schema": schema,
        },
    }
    request = Request(
        endpoint.rstrip("/") + "/v1/chat/completions",
        data=json.dumps(payload, ensure_ascii=False).encode("utf-8"),
        headers=headers,
    )
    try:
        with urlopen(request, timeout=timeout) as response:
            completion = json.loads(response.read(65537))
    except HTTPError:
        raise PlanError(502, "模型服务拒绝请求，请检查服务配置。") from None
    except (OSError, ValueError):
        raise PlanError(502, "模型服务暂不可用，请检查服务状态。") from None
    try:
        return json.loads(completion["choices"][0]["message"]["content"])
    except (IndexError, KeyError, ValueError, TypeError):
        raise PlanError(502, "模型没有返回有效的 JSON，请重试。") from None


def generate_box_intent(text, endpoint, model, key):
    schema = {
        "type": "object",
        "properties": {"intent": {"enum": list(BOX_INTENTS)}},
        "required": ["intent"],
        "additionalProperties": False,
    }
    result = model_json(text, endpoint, model, key, BOX_PROMPT, schema, max_tokens=48, timeout=55)
    if not isinstance(result, dict) or set(result) != {"intent"} or result["intent"] not in BOX_INTENTS:
        raise PlanError(502, "模型没有返回有效的找箱任务意图，请重试。")
    return result


def generate_formation_intent(text, endpoint, model, key):
    schema = {
        "type": "object",
        "properties": {
            "intent": {"enum": list(FORMATION_INTENTS)},
            "center": {"type": "integer", "minimum": 0, "maximum": 4},
            "shape": {"enum": ["front_back", "vertical", "unclear"]},
        },
        "required": ["intent", "center", "shape"],
        "additionalProperties": False,
    }
    result = model_json(text, endpoint, model, key, FORMATION_PROMPT, schema,
                        max_tokens=64, timeout=35)
    if not isinstance(result, dict) or set(result) != {"intent", "center", "shape"}:
        raise PlanError(502, "模型没有返回有效的队形口令解析，请重试。")
    intent, center, shape = result["intent"], result["center"], result["shape"]
    if intent == "unclear" and type(center) is int and center == 0 and shape == "unclear":
        return result
    if intent != "formation" or type(center) is not int or center not in (1, 2, 3, 4) or shape not in ("front_back", "vertical"):
        raise PlanError(502, "模型返回的中心机号或队形类型无效，请重试。")
    return result


def generate_plan(text, endpoint, model, key, *, is_web=False, compact=False):
    actions = WEB_ACTIONS if is_web else ACTIONS
    prompt = compact_prompt(is_web) if compact else web_prompt() if is_web else PROMPT
    schema = {
        "type": "object",
        "properties": {"steps": {"type": "array", "items": {"enum": sorted(actions)}, "maxItems": MAX_STEPS}},
        "required": ["steps"],
        "additionalProperties": False,
    }
    result = model_json(text, endpoint, model, key, prompt, schema,
                        max_tokens=96 if compact else 256, timeout=55 if compact else 35)
    try:
        if not isinstance(result, dict) or set(result) != {"steps"}:
            raise ValueError()
        steps = result["steps"]
        if not isinstance(steps, list) or len(steps) > MAX_STEPS:
            raise ValueError()
        if any(not isinstance(step, str) or step not in actions for step in steps):
            raise ValueError()
    except (IndexError, KeyError, ValueError, TypeError):
        raise PlanError(502, "模型没有返回有效的阶段计划，请重试。") from None
    return {"steps": steps, "note": "" if steps else "没有可提交的阶段。请使用载荷预设口令或通过原操作面板处理。"}

def load_ai_settings():
    try:
        with AI_CONFIG.open(encoding="utf-8-sig") as file:
            settings = json.load(file)
    except (OSError, ValueError):
        return {}
    if not isinstance(settings, dict):
        return {}
    return {key: value for key, value in settings.items() if isinstance(value, str)}


def handle_plan(handler, *, require_session):
    settings = load_ai_settings()
    endpoint = os.environ.get("M3_AI_MODEL_URL", settings.get("model_url", "")).strip()
    model = os.environ.get("M3_AI_MODEL", settings.get("model", "qwen3-1.7b-v9")).strip()
    try:
        if not endpoint or not model:
            raise PlanError(503, "大模型服务尚未配置。")
        import m3_account as account
        if require_session and not account.expires(handler.headers):
            raise PlanError(401, "请先登录网页账号。")
        if handler.headers.get_content_type() != "application/json":
            raise PlanError(415, "需要 JSON 请求。")
        try:
            length = int(handler.headers.get("Content-Length", ""))
        except ValueError:
            raise PlanError(400, "请求长度无效。") from None
        if not 0 < length <= MAX_INPUT_BYTES:
            raise PlanError(413, "口令请求过长或为空。")
        try:
            data = json.loads(handler.rfile.read(length))
        except TimeoutError:
            raise PlanError(408, "读取口令超时。") from None
        except (ValueError, UnicodeError):
            raise PlanError(400, "口令格式无效。") from None
        text = data.get("text") if isinstance(data, dict) else None
        if not isinstance(text, str) or not 1 <= len(text.strip()) <= MAX_INPUT_CHARS:
            raise PlanError(400, f"请输入 1 到 {MAX_INPUT_CHARS} 字的口令。")
        is_web = data.get("surface") == "web"
        box_intent = is_web and data.get("task") == "box_inspection"
        formation_intent = is_web and data.get("task") == "formation_intent"
        if is_web and not box_intent and not formation_intent and readonly_status_query(text):
            send_json(handler, 200, {"steps": ["STATUS"], "note": "按只读状态查询解析，不生成飞行动作。"})
            return
        direct = [] if box_intent or formation_intent else explicit_steps(text, is_web)
        if direct:
            send_json(handler, 200, {"steps": direct, "note": ""})
            return
        if not box_intent and not formation_intent and UNSUPPORTED_PARAMETERS.search(text):
            send_json(handler, 200, {
                "steps": [],
                "note": "当前阶段接口无法携带距离、高度、时长、条件或机号。请在界面选机，并使用已有的载荷预设。",
            })
            return
        if not MODEL_SLOT.acquire(blocking=False):
            raise PlanError(429, "正在生成另一份计划，请稍后重试。")
        try:
            key = os.environ.get("M3_AI_MODEL_KEY", settings.get("model_key", ""))
            if box_intent:
                plan = generate_box_intent(text.strip(), endpoint, model, key)
            elif formation_intent:
                plan = generate_formation_intent(text.strip(), endpoint, model, key)
            else:
                plan = generate_plan(text.strip(), endpoint, model, key,
                                     is_web=is_web, compact=settings.get("compact_prompt") == "1")
        finally:
            MODEL_SLOT.release()
        send_json(handler, 200, plan)
    except PlanError as error:
        send_json(handler, error.status, {"detail": error.detail})


def send_json(handler, status, data):
    body = json.dumps(data, ensure_ascii=False).encode("utf-8")
    handler.send_response(status)
    handler.send_header("Content-Type", "application/json; charset=utf-8")
    handler.send_header("Content-Length", str(len(body)))
    handler.send_header("Cache-Control", "no-store")
    handler.end_headers()
    handler.wfile.write(body)


class LocalPlannerHandler(BaseHTTPRequestHandler):
    timeout = 10

    def do_POST(self):
        if self.path == ROUTE:
            handle_plan(self, require_session=False)
        else:
            self.send_error(404)


if __name__ == "__main__":
    with ThreadingHTTPServer(("127.0.0.1", 8789), LocalPlannerHandler) as server:
        server.serve_forever()

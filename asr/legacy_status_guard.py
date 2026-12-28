"""Conservative read-only status intent; never parses mixed action requests."""
import re


def readonly_status_query(text):
    compact=re.sub(r'\s+','',text).rstrip('。！？!?')
    words=r'(?:请|帮我|麻烦|给我|查询|查看|看看|看下|显示|了解|检查|一下|当前|现在|这个|无人机|飞机|语音|飞行|任务|执行|的|状态|进度|到|了|哪|一|步|如何|怎样|怎么样|是什么|是|什么)'
    return bool(re.fullmatch(words+'+',compact) and re.search(r'状态|进度|哪一步',compact))


def patch(text):
    if 'from legacy_status_guard import readonly_status_query' not in text:
        text=text.replace('from pathlib import Path','from pathlib import Path\nfrom legacy_status_guard import readonly_status_query',1)
        marker='        direct = [] if box_intent or formation_intent else explicit_steps(text, is_web)'
        assert marker in text
        text=text.replace(marker,'''        if is_web and not box_intent and not formation_intent and readonly_status_query(text):
            send_json(handler, 200, {"steps": ["STATUS"], "note": "按只读状态查询解析，不生成飞行动作。"})
            return
'''+marker)
    return text


if __name__=='__main__':
    from pathlib import Path
    root=Path('/mnt/c/Users/ren/AppData/Local/Temp/m3-ai-integration/new-cloud-stage/C/asr')
    path=root/'ai_planner.py'
    path.write_text(patch(path.read_text()),encoding='utf-8')
    (root/'legacy_status_guard.py').write_bytes(Path(__file__).read_bytes())
    for sentence in ('请查询当前语音飞行任务的状态','帮我看看当前任务执行到了哪一步','显示当前飞机状态'):
        assert readonly_status_query(sentence)
    for sentence in ('查询状态，然后起飞','先看看当前状态并执行航迹','执行编排','查询状态，停止任务','不要查询状态，出发'):
        assert not readonly_status_query(sentence)
    print('PASS: pure status queries remain read-only; mixed action requests are not rewritten')

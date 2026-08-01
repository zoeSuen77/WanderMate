from app.agent.router import SimpleIntentRouter
from app.schemas import TaskIntent


def test_router_prioritizes_complex_tasks_and_classifies_simple_reads() -> None:
    router = SimpleIntentRouter()

    assert router.classify("把总预算降到 2500 并重新规划") is TaskIntent.COMPLEX_PLANNING
    assert router.classify("把宽窄巷子加入今天") is TaskIntent.ADD_ITEM
    assert router.classify("删除这个地点") is TaskIntent.DELETE_ITEM
    assert router.classify("把这个地点移到第2天") is TaskIntent.MOVE_ITEM
    assert router.classify("我的预算还剩多少") is TaskIntent.BUDGET
    assert router.classify("检查一下时间冲突") is TaskIntent.CONSTRAINTS
    assert router.classify("附近有火锅吗") is TaskIntent.PLACE_SEARCH
    assert router.classify("今天的路线多久") is TaskIntent.ROUTE_QUERY
    assert router.classify("重庆周六会下雨吗") is TaskIntent.WEATHER
    assert router.classify("根据我上传的攻略，磁器口几点去") is TaskIntent.KNOWLEDGE
    assert router.classify("攻略里写的当前预算还剩多少") is TaskIntent.BUDGET
    assert router.classify("攻略里写的明天天气怎么样") is TaskIntent.WEATHER
    assert router.classify("攻略里推荐的路线怎么走") is TaskIntent.ROUTE_QUERY
    assert router.classify("第二天有哪些安排") is TaskIntent.TRIP_CONTEXT
    assert router.classify("你好") is TaskIntent.UNKNOWN


def test_place_keyword_removes_request_filler() -> None:
    assert SimpleIntentRouter().place_keyword("请帮我找一下附近的火锅") == "火锅"


def test_write_parser_extracts_keyword_and_target_day() -> None:
    router = SimpleIntentRouter()
    assert router.add_keyword("把宽窄巷子加入今天") == "宽窄巷子"
    assert router.target_day_number("把这个地点移到第二天") == 2

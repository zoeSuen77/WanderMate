import re

from app.schemas import TaskIntent


class SimpleIntentRouter:
    """Routes bounded read-only tasks without spending an LLM call."""

    _delete = re.compile(r"(删除|移除|去掉|删掉).*(这个|当前|地点|景点|餐厅|酒店)?", re.IGNORECASE)
    _move = re.compile(r"(移到|移动到|挪到|放到|改到).{0,8}第?([一二三四五六七八九十\d]+)天", re.IGNORECASE)
    _add = re.compile(r"(添加|加入|加到|放进)", re.IGNORECASE)
    _complex = re.compile(
        r"(生成|制定|重做|重新规划|整体调整|跨日|拆到|预算.{0,8}(降到|控制|不超过)|"
        r"plan\s+(a|my)|replan|regenerate)",
        re.IGNORECASE,
    )
    _weather = re.compile(r"(天气|气温|下雨|降雨|晴天|穿什么|weather|temperature)", re.IGNORECASE)
    _knowledge = re.compile(
        r"(攻略|旅行笔记|游记|上传的?(资料|文档)|资料里|文档里|笔记里|根据.{0,12}(资料|攻略|笔记))",
        re.IGNORECASE,
    )
    _place = re.compile(
        r"(找|搜索|推荐|附近|哪里有|餐厅|饭店|酒店|民宿|景点|咖啡|火锅|"
        r"search|recommend|restaurant|hotel|attraction)",
        re.IGNORECASE,
    )
    _route = re.compile(r"(路线|怎么走|怎么去|通勤|交通|多久|距离|route|directions)", re.IGNORECASE)
    _budget = re.compile(r"(预算|花费|费用|还剩|超支|多少钱|budget|cost)", re.IGNORECASE)
    _constraints = re.compile(r"(冲突|重叠|合理吗|可行|检查行程|约束|conflict|constraint)", re.IGNORECASE)
    _context = re.compile(r"(行程|安排|第[一二三四五六七八九十\d]+天|有哪些|计划|itinerary|schedule)", re.IGNORECASE)

    def classify(self, message: str) -> TaskIntent:
        text = message.strip()
        if self._delete.search(text):
            return TaskIntent.DELETE_ITEM
        if self._move.search(text):
            return TaskIntent.MOVE_ITEM
        if self._add.search(text):
            return TaskIntent.ADD_ITEM
        if self._complex.search(text):
            return TaskIntent.COMPLEX_PLANNING
        if self._weather.search(text):
            return TaskIntent.WEATHER
        if self._route.search(text):
            return TaskIntent.ROUTE_QUERY
        if self._budget.search(text):
            return TaskIntent.BUDGET
        if self._constraints.search(text):
            return TaskIntent.CONSTRAINTS
        if self._knowledge.search(text):
            return TaskIntent.KNOWLEDGE
        if self._place.search(text):
            return TaskIntent.PLACE_SEARCH
        if self._context.search(text):
            return TaskIntent.TRIP_CONTEXT
        return TaskIntent.UNKNOWN

    def is_budget_replan(self, message: str) -> bool:
        return bool(self._complex.search(message) and self._budget.search(message))

    def target_day_number(self, message: str) -> int | None:
        match = self._move.search(message) or re.search(r"第?([一二三四五六七八九十\d]+)天", message)
        if not match:
            return None
        value = match.group(2) if match.lastindex and match.lastindex >= 2 else match.group(1)
        if value.isdigit():
            return int(value)
        numbers = {"一": 1, "二": 2, "三": 3, "四": 4, "五": 5, "六": 6, "七": 7, "八": 8, "九": 9, "十": 10}
        return numbers.get(value)

    def add_keyword(self, message: str) -> str:
        text = re.sub(r"(请|帮我|把|将|添加|加入|加到|放进|安排|我的?|行程|今天|第[一二三四五六七八九十\d]+天)", " " , message)
        text = re.sub(r"[，。！？,.!?]", " " , text)
        return re.sub(r"\s+", " " , text).strip()

    def place_keyword(self, message: str) -> str:
        text = re.sub(
            r"(请|帮我|可以|找(?:一下|找)?|查(?:一下|查)?|搜索|推荐|附近的?|哪里有|有没有|想吃|想去)",
            " ",
            message,
            flags=re.IGNORECASE,
        )
        text = re.sub(r"[，。！？,.!?]", " ", text)
        return re.sub(r"\s+", " ", text).strip()

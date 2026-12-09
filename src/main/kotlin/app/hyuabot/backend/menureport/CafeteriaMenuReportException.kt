package app.hyuabot.backend.menureport

/** 오늘 메뉴에 없는 대상. 메뉴가 갱신되어 바뀐 경우도 여기에 해당한다. */
class CafeteriaMenuReportTargetNotFoundException : RuntimeException()

class CafeteriaMenuReportRateLimitedException : RuntimeException()

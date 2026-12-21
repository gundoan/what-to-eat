"""부하 테스트 결과로 docs/load-test.md의 그래프를 그린다.

부하 테스트 프로그램(Java)과 따로, 문서용 그래프만 그리는 스크립트다. Python 3과 matplotlib가 필요하다.

    pip install matplotlib
    python draw_charts.py <ramp 결과 csv> <server-stats의 host.csv> <그림을 넣을 폴더> [502가 몰린 시각=건수 ...] [--after]

예 (2026-12-21 처음 잰 결과, 그래프 3개):

    python draw_charts.py ../docs/load-test/ramp-20261221-014938.csv \
        ../docs/load-test/server-stats-20261221T0133Z/host.csv ../docs/load-test 01:59:36=164 02:03:01=28

예 (2026-12-21 메모리를 고친 뒤 잰 결과, 그래프 2개):

    python draw_charts.py ../docs/load-test/ramp-20261221-065914.csv \
        ../docs/load-test/server-stats-20261221T0657Z/host.csv ../docs/load-test --after

502가 몰린 시각(UTC)은 Caddy 로그에서 센다(docs/load-test.md의 "병목 분석").
--after를 붙이면 파일 이름 끝에 -after를, 제목 앞에 "메모리를 고친 뒤"를 붙인다.
처음 그래프와 견주는 데 쓰는 응답 시간과 서버 CPU 그래프만 그린다.
"""
import csv
import sys
from datetime import datetime, timezone

import matplotlib

matplotlib.use("Agg")
import matplotlib.dates as mdates
import matplotlib.pyplot as plt
from matplotlib import font_manager

# 색은 두 가지만 쓴다(파랑, 주황). 글자는 계열 색이 아니라 회색 계열로 쓴다.
BLUE, ORANGE = "#257de0", "#f47230"
TEXT, MUTED, GRID, AXIS = "#191919", "#666666", "#e7e7e7", "#c2c2c2"

# 한글 글꼴: 설치된 것 중 앞에 있는 것을 쓴다(Windows, macOS, Linux 순).
KOREAN_FONTS = ["Malgun Gothic", "AppleGothic", "NanumGothic", "Noto Sans KR"]
INSTALLED = {f.name for f in font_manager.fontManager.ttflist}
FONT = next((name for name in KOREAN_FONTS if name in INSTALLED), "sans-serif")

plt.rcParams.update({
    "font.family": FONT,
    "axes.unicode_minus": False,
    "font.size": 10,
    "text.color": TEXT,
    "axes.labelcolor": MUTED,
    "axes.edgecolor": AXIS,
    "xtick.color": MUTED,
    "ytick.color": MUTED,
    "axes.grid": True,
    "grid.color": GRID,
    "grid.linewidth": 0.8,
    "axes.spines.top": False,
    "axes.spines.right": False,
    "legend.frameon": False,
    "savefig.dpi": 160,
    "savefig.bbox": "tight",
})


def line(ax, x, y, color, label):
    ax.plot(x, y, color=color, linewidth=2, marker="o", markersize=8,
            markeredgecolor="white", markeredgewidth=2, label=label, zorder=3)



def read_ramp(path):
    with open(path, encoding="utf-8") as f:
        return list(csv.DictReader(f))


def ramp_latency(rows, out, suffix="", title_prefix=""):
    from matplotlib.ticker import FixedLocator, NullLocator
    rooms = [int(r["rooms"]) for r in rows]
    update = [float(r["update_all_p95_ms"]) / 1000 for r in rows]
    action = [float(r["action_p95_ms"]) / 1000 for r in rows]
    passed_last = max((int(r["rooms"]) for r in rows if r["passed"] == "true"), default=None)

    fig, ax = plt.subplots(figsize=(7.4, 4.4))
    ax.set_yscale("log")
    line(ax, rooms, update, BLUE, "화면 갱신 p95 (방 전체가 받기까지)")
    line(ax, rooms, action, ORANGE, "버튼 요청 p95")
    for y, text in ((1.0, "화면 갱신 기준 1초"), (0.5, "버튼 요청 기준 0.5초")):
        ax.axhline(y, color=MUTED, linewidth=1, linestyle=(0, (4, 3)), zorder=2)
        ax.text(rooms[-1] * 1.11, y, text, color=MUTED, fontsize=9, va="center", ha="right",
                bbox=dict(facecolor="white", edgecolor="none", pad=1.5))
    if passed_last:
        ax.axvline(passed_last, color=AXIS, linewidth=1, zorder=1)
        # 글자는 세로선 오른쪽에 둔다. 다음 단계의 화면 갱신 선이 글자 높이(1.5초 위)로 올라오면 겹치므로 왼쪽에 둔다.
        after_pass = [u for n, u in zip(rooms, update) if n > passed_last]
        right_free = not after_pass or after_pass[0] < 1.5
        ax.text(passed_last + 2 if right_free else passed_last - 2, 3.0,
                f"기준을 지킨\n마지막 단계\n(방 {passed_last}개)",
                color=MUTED, fontsize=9, va="center", ha="left" if right_free else "right")
    ax.annotate("화면 갱신", (rooms[-1], update[-1]), xytext=(9, 0), textcoords="offset points",
                color=TEXT, fontsize=9, va="center")
    ax.annotate("버튼 요청", (rooms[-1], action[-1]), xytext=(9, 0), textcoords="offset points",
                color=TEXT, fontsize=9, va="center")
    for r, u in zip(rows, update):
        if r["passed"] != "true" and int(r["errors"]) > 0 and u <= 1.0:
            ax.annotate(f"방 {r['rooms']}개: 응답 시간은 기준 안이지만\n502 에러 {int(r['errors'])}건이 나서 기준 넘음",
                        (int(r["rooms"]), u), xytext=(14, -34), textcoords="offset points", ha="left", va="top",
                        color=MUTED, fontsize=8.5, arrowprops=dict(arrowstyle="-", color=MUTED, linewidth=1))
    ticks = [0.02, 0.05, 0.1, 0.2, 0.5, 1, 2, 5, 10, 20]
    ax.yaxis.set_major_locator(FixedLocator(ticks))
    ax.yaxis.set_minor_locator(NullLocator())
    ax.set_yticklabels([f"{t:g}초" for t in ticks])
    ax.set_ylim(0.02, 40)
    ax.set_xlabel("동시에 진행한 방 수 (10명 방, 연결 수 = 방 수 × 10)")
    ax.set_ylabel("p95 응답 시간 (로그 눈금)")
    ax.set_xticks(rooms)
    ax.set_xlim(0, rooms[-1] * 1.13)
    ax.legend(loc="upper left")
    ax.set_title(f"{title_prefix}방 수를 늘릴 때 응답 시간", loc="left", fontsize=12, color=TEXT)
    fig.savefig(f"{out}/ramp-latency{suffix}.png")
    plt.close(fig)


def ramp_throughput(rows, out):
    rooms = [int(r["rooms"]) for r in rows]
    actions = [float(r["actions_per_sec"]) for r in rows]
    events = [float(r["sse_events_per_sec"]) for r in rows]

    fig, (left, right) = plt.subplots(1, 2, figsize=(8.4, 3.6))
    line(left, rooms, actions, BLUE, "버튼 요청")
    left.set_title("처리한 버튼 요청 (건/초)", loc="left", fontsize=11, color=TEXT)
    top = max(range(len(actions)), key=lambda i: actions[i])
    left.annotate(f"가장 많음 {actions[top]:.0f}건/초", (rooms[top], actions[top]), xytext=(0, 12),
                  textcoords="offset points", ha="center", color=TEXT, fontsize=9)
    left.set_ylim(0, max(actions) * 1.2)
    line(right, rooms, events, BLUE, "SSE")
    right.set_title("참여자가 받은 화면 갱신 (건/초)", loc="left", fontsize=11, color=TEXT)
    peak = max(range(len(events)), key=lambda i: events[i])
    right.annotate(f"가장 많음 {events[peak]:.0f}건/초 (방 {rooms[peak]}개)", (rooms[peak], events[peak]),
                   xytext=(10, 0), textcoords="offset points", ha="left", va="center", color=TEXT, fontsize=9)
    right.set_ylim(0, max(events) * 1.2)
    for ax in (left, right):
        ax.set_xticks(rooms)
        ax.tick_params(axis="x", labelsize=8)
        ax.set_xlabel("동시에 진행한 방 수")
        ax.set_xlim(0, rooms[-1] * 1.08)
    fig.tight_layout(w_pad=3)
    fig.savefig(f"{out}/ramp-throughput.png")
    plt.close(fig)


def parse_time(value):
    return datetime.strptime(value, "%Y-%m-%dT%H:%M:%SZ").replace(tzinfo=timezone.utc)


def server_timeline(rows, host_path, bursts, out, suffix="", title_prefix=""):
    with open(host_path, encoding="utf-8") as f:
        host = list(csv.DictReader(f))
    start = datetime.fromisoformat(rows[0]["started_utc"][:19]).replace(tzinfo=timezone.utc)
    end = datetime.fromisoformat(rows[-1]["ended_utc"][:19]).replace(tzinfo=timezone.utc)
    pad = (end - start) / 40
    host = [h for h in host if start - pad * 4 <= parse_time(h["time_utc"]) <= end + pad]
    t = [parse_time(h["time_utc"]) for h in host]
    busy = [int(h["cpu_user"]) + int(h["cpu_system"]) for h in host]
    iowait = [int(h["cpu_iowait"]) for h in host]

    fig, ax = plt.subplots(figsize=(9.0, 4.0))
    ax.plot(t, busy, color=BLUE, linewidth=2, label="CPU 사용 (user + system)", zorder=3)
    ax.plot(t, iowait, color=ORANGE, linewidth=2, label="디스크를 기다린 시간 (iowait)", zorder=3)
    for r in rows:
        s = datetime.fromisoformat(r["started_utc"][:19]).replace(tzinfo=timezone.utc)
        ax.axvline(s, color=GRID, linewidth=1, zorder=1)
        label = f"방 {r['rooms']}개" if r is rows[0] else f"{r['rooms']}개"
        ax.text(s, 101.5, label, color=MUTED, fontsize=8, ha="left", va="bottom")
    for when, count in bursts:
        near = min(range(len(t)), key=lambda i: abs((t[i] - when).total_seconds()))
        peak = max(iowait[max(0, near - 2):near + 3])
        ax.annotate(f"이때 502 {count}건", (when, peak), xytext=(-12, 8), textcoords="offset points",
                    ha="right", va="bottom", color=TEXT, fontsize=8.5,
                    bbox=dict(facecolor="white", edgecolor="none", pad=1),
                    arrowprops=dict(arrowstyle="-", color=MUTED, linewidth=1))
    if not bursts:
        # 502가 없었으면 iowait가 가장 높았던 값을 적어 둔다(처음 그래프의 솟은 값과 견줄 수 있게).
        top = max(range(len(iowait)), key=lambda i: iowait[i])
        ax.annotate(f"iowait 가장 높을 때 {iowait[top]}%", (t[top], iowait[top]), xytext=(10, 22),
                    textcoords="offset points", ha="left", va="bottom", color=TEXT, fontsize=8.5,
                    bbox=dict(facecolor="white", edgecolor="none", pad=1),
                    arrowprops=dict(arrowstyle="-", color=MUTED, linewidth=1))
    ax.annotate("CPU 사용", (t[-1], busy[-1]), xytext=(6, 0), textcoords="offset points",
                color=TEXT, fontsize=8.5, va="center")
    ax.annotate("iowait", (t[-1], iowait[-1]), xytext=(6, 0), textcoords="offset points",
                color=TEXT, fontsize=8.5, va="center")
    ax.set_ylim(0, 100)
    ax.set_ylabel("서버 CPU 시간 비율 (%)")
    ax.set_xlabel("시각 (UTC)")
    ax.xaxis.set_major_formatter(mdates.DateFormatter("%H:%M", tz=timezone.utc))
    ax.legend(loc="lower right", ncol=2, bbox_to_anchor=(1, -0.32))
    ax.set_title(f"{title_prefix}운영 서버(t4g.small, vCPU 2개)의 CPU", loc="left", fontsize=12, color=TEXT,
                 pad=22)
    fig.savefig(f"{out}/server-cpu{suffix}.png")
    plt.close(fig)


if __name__ == "__main__":
    args = sys.argv[1:]
    after = "--after" in args
    args = [a for a in args if a != "--after"]
    ramp_path, host_path, out = args[:3]
    rows = read_ramp(ramp_path)
    day = rows[0]["started_utc"][:10]
    bursts = []
    for arg in args[3:]:
        hms, count = arg.split("=")
        bursts.append((parse_time(f"{day}T{hms}Z"), int(count)))
    if after:
        ramp_latency(rows, out, "-after", "메모리를 고친 뒤, ")
        server_timeline(rows, host_path, bursts, out, "-after", "메모리를 고친 뒤, ")
    else:
        ramp_latency(rows, out)
        ramp_throughput(rows, out)
        server_timeline(rows, host_path, bursts, out)
    print("ok")

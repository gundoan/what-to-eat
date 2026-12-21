#!/bin/sh
# 부하 테스트 동안 서버(EC2)의 자원 사용량을 CSV로 남긴다. 서버에서 실행하고, 테스트가 끝나면 멈춘다.
#
#   sh server-stats.sh [출력 폴더] [간격(초)]     예: sh server-stats.sh ~/loadtest-stats 5
#   멈추기: Ctrl+C, 또는 백그라운드로 띄웠으면 pkill -f server-stats.sh
#
# 남기는 파일
# - containers.csv: 컨테이너(app, mysql, caddy)마다 CPU, 메모리, 네트워크, 프로세스·스레드 수 (docker stats)
#   CPU는 코어 하나를 100%로 센다. t4g.small은 코어가 2개라 서버 전체는 200%까지 나온다.
# - host.csv: 서버 전체 CPU(user, system, idle, iowait, steal)와 남은 메모리 (vmstat)
#   steal은 t4g 같은 버스트 인스턴스가 CPU 크레딧을 다 써서 느려졌는지 볼 때 쓴다.
#
# 시각은 UTC라서, 부하 테스트 결과 CSV의 started_utc, ended_utc와 맞춰 볼 수 있다.
set -u

out=${1:-server-stats}
interval=${2:-5}
mkdir -p "$out"

echo "time_utc,container,cpu_percent,mem_used,mem_limit,mem_percent,net_in,net_out,block_in,block_out,pids" \
	> "$out/containers.csv"
echo "time_utc,run_queue,free_kb,cpu_user,cpu_system,cpu_idle,cpu_iowait,cpu_steal" > "$out/host.csv"

# docker stats는 "350MiB / 768MiB"처럼 두 값을 " / "로 붙여 주므로, 쉼표로 바꿔 칸을 나눈다.
(
	while true; do
		now=$(date -u +%Y-%m-%dT%H:%M:%SZ)
		docker stats --no-stream \
			--format '{{.Name}},{{.CPUPerc}},{{.MemUsage}},{{.MemPerc}},{{.NetIO}},{{.BlockIO}},{{.PIDs}}' \
			| sed -e 's# / #,#g' -e "s#^#$now,#" >> "$out/containers.csv"
		sleep "$interval"
	done
) &
containers=$!

# vmstat의 처음 두 줄은 제목, 셋째 줄은 켜진 뒤 평균이라 버리고, 그 뒤 줄마다 시각을 붙인다.
# (awk를 쓰면 Ubuntu 기본 awk(mawk)가 입력을 모아 두었다가 처리해서 줄이 바로 남지 않는다.)
vmstat -n "$interval" | {
	skip=3
	while read -r r b swpd free buff cache si so bi bo intr ctx us sy id wa st rest; do
		if [ "$skip" -gt 0 ]; then
			skip=$((skip - 1))
			continue
		fi
		echo "$(date -u +%Y-%m-%dT%H:%M:%SZ),$r,$free,$us,$sy,$id,$wa,$st"
	done >> "$out/host.csv"
} &
host=$!

trap 'kill "$containers" "$host" 2>/dev/null; exit 0' INT TERM
echo "기록 중: $out/containers.csv, $out/host.csv"
wait

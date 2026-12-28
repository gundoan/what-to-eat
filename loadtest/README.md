# 부하 테스트 프로그램

서비스가 동시에 방을 몇 개까지 버티는지 재는 프로그램이다. 잰 결과와 해석은 [docs/load-test.md](../docs/load-test.md)에, 이렇게 만든 이유는 [기술 결정 79번](../docs/decisions.md#79-부하-테스트-방법)에 있다.

- 가상 참여자가 실제 브라우저처럼 움직인다: 링크로 참여 → 방 화면(SSE)을 열어 둠 → 단계마다 1~5초 생각하고 버튼(제안, 이 메뉴로 하기, 정리 끝냄, 투표 등)을 누른다.
- 서비스 코드에 기대지 않고 API를 밖에서 부르는 별도 프로그램이다. 그래서 실제 사용자와 같은 길(Caddy → 앱 → MySQL)로 잰다.
  - API 응답도 브라우저처럼 압축(gzip)해서 받는다. Caddy가 압축하는 데 쓰는 CPU까지 실제와 같게 재기 위해서다(SSE는 서버가 압축하지 않는다).
- 가상 참여자 한 명은 가상 스레드(Java 21+) 하나가 맡는다. 가상 스레드는 가벼워서 수천 명이 각자 기다려도 된다.

## 재는 것

| 값 | 뜻 |
|---|---|
| 버튼 요청 | 시작, 제안, 다 좋음, 이 메뉴로 하기, 정리 끝냄, 투표, 메뉴 정하기 요청을 보내고 응답을 받기까지 걸린 시간 (2xx만) |
| 화면 갱신 (한 사람) | 한 사람이 버튼을 누른 순간부터, 방의 다른 한 사람 화면(SSE)에 그 결과가 도착하기까지 |
| 화면 갱신 (방 전체) | 같은 행동이 방의 다른 사람 **모두**에게 도착하기까지 (가장 늦게 받은 사람 기준) |
| 거절 | 4xx. 서비스 규칙대로 거절한 것이라 에러와 따로 센다 (예: 고르는 사이에 다른 사람이 내 메뉴로 옮겨 와서 "이 메뉴로 하기"가 `409 MENU_HAS_JOINERS`) |
| 에러 | 5xx, 시간 초과(30초), 연결 실패 |
| 못 받은 갱신 | 판이 끝날 때까지 받지 못한 화면 갱신 (받아야 할 사람 수 기준) |
| 하트비트 간격 | 같은 연결에 ping이 온 간격. 서버는 10초마다 보내므로, 길어지면 보내는 일이 밀린 것이다 |
| 부하 보내는 쪽 CPU | 이 프로그램을 돌리는 컴퓨터의 CPU. 높으면 잰 시간에 부하 보내는 쪽이 느려진 몫이 섞인다 |

시간은 평균 대신 p50, p95, p99로 본다. p95는 "100번 중 95번은 이보다 빨랐다"는 뜻이다. 평균은 드물게 아주 느린 요청을 가린다.

**화면 갱신을 재는 방법**: 서버는 방 상태가 바뀔 때마다 버전을 1씩 올리고, 버튼 요청의 응답에 바뀐 뒤의 버전(V)을 담아 준다. 그래서 다른 사람이 버전 V 이상인 화면 정보를 받은 순간이 "그 행동이 도착한 순간"이다. 가상 참여자가 모두 한 프로그램 안에 있어서, 누른 시각과 받은 시각을 같은 시계로 바로 비교할 수 있다([UpdateTracker.java](src/main/java/com/whattoeat/loadtest/UpdateTracker.java)).

**통과 기준**: 화면 갱신(방 전체) p95 1초 이하, 버튼 요청 p95 0.5초 이하, 에러·못 받은 갱신·실패한 판이 모두 0.

## 시나리오

| 시나리오 | 하는 일 | 알고 싶은 것 |
|---|---|---|
| `one-game` | 50명 방 하나가 처음부터 결과까지 한 판을 한다 | 프로그램이 제대로 도는지. 요청 종류별 시간도 보여 준다 |
| `ramp` | 10명 방을 10 → 20 → 40 → 80 → 160개로 늘리며, 방마다 판을 쉬지 않고 이어서 한다. 단계마다 30초 기다린 뒤 180초 동안 잰다 | 버튼과 화면 갱신이 몰릴 때 어디서 기준을 넘는지 (처리량 한계) |
| `idle` | 50명 방을 열어만 두고(대기 중) 연결을 500 → 1,000 → 2,000 → 4,000개로 늘린다. 단계마다 60초 지켜본다 | 열어 둔 연결을 몇 개까지 버티는지 (연결 수 한계) |

- 생각하는 시간(1~5초)은 실제 사람보다 훨씬 짧다. 부하를 압축해서 거는 것이라, ramp의 "방 N개"는 실제 방 수가 아니라 부하의 크기다. 실제 방 수로 바꾸는 방법은 [docs/load-test.md](../docs/load-test.md)에 있다.
- 운영 서버를 무너뜨리지 않도록 스스로 멈춘다.
  - ramp: 화면 갱신이나 버튼 요청의 p95가 10초를 넘거나, 에러가 버튼 요청의 5% 이상이거나, 성공한 버튼 요청이 없으면 방을 더 늘리지 않는다.
  - idle: 방을 하나라도 열지 못했거나 연결이 하나라도 끊기면 연결을 더 늘리지 않는다.

## 만들기

Java 25가 필요하다.

```bash
cd loadtest
./gradlew jar      # build/libs/loadtest.jar
```

jar 안에 라이브러리(Jackson)까지 들어 있어서, 부하를 보낼 컴퓨터에는 이 파일 하나와 자바만 있으면 된다.

## 내 PC에서 리허설하기

운영 서버에 부하를 주기 전에, 배포용 구성을 내 PC에 띄워서 프로그램이 제대로 도는지 본다.

```bash
# 레포 루트에서: 배포용 구성(앱, MySQL, Caddy)을 요청 수 제한을 끄고 띄운다. https://localhost
RATE_LIMIT_ENABLED=false docker compose -f compose.prod.yaml up -d --build

cd loadtest
java -Dstdout.encoding=UTF-8 -jar build/libs/loadtest.jar --target https://localhost --insecure
java -Dstdout.encoding=UTF-8 -jar build/libs/loadtest.jar --target https://localhost --insecure \
  --scenario ramp --steps 2,4 --warmup-seconds 15 --step-seconds 45
java -Dstdout.encoding=UTF-8 -jar build/libs/loadtest.jar --target https://localhost --insecure \
  --scenario idle --steps 100,200 --hold-seconds 25

# 끝나면 내린다. 데이터(볼륨)는 남는다.
docker compose -f ../compose.prod.yaml down
```

- `RATE_LIMIT_ENABLED=false`: 요청 수 제한([결정 84번](../docs/decisions.md#84-요청-수-제한))을 끈다. 이 프로그램은 가상 참여자 모두가 컴퓨터 한 대(IP 하나)에서 보내서, 켜 두면 한 번에 120개를 쓴 뒤로는 1초에 10개만 받고 나머지는 429로 거절된다. 아래 실험들도 같다. 결정 80, 82, 83번 실험은 제한을 만들기 전에 해서 명령에 이 값이 없다. 다시 할 때는 붙인다.
- `--insecure`: Caddy가 localhost용으로 스스로 만든 인증서는 자바가 믿지 않아서 검사를 끈다. 리허설에서만 쓴다.
- `-Dstdout.encoding=UTF-8`: 윈도우 터미널에서 한글이 깨지지 않게 한다.
- 내 PC에서는 서버와 이 프로그램이 같은 컴퓨터에서 돌아서, "부하 보내는 쪽 CPU"에 서버 몫도 섞인다.

### 메모리 나눠 보기 (결정 80번에서 쓴 방법)

연결이 늘 때 앱, Caddy, MySQL의 메모리가 얼마나 느는지 내 PC에서 잰다. 앞의 리허설과 달리 레포 루트에서 실행한다. jar는 위에서처럼 `loadtest` 폴더에서 `./gradlew jar`로 먼저 만들어 둔다.

```bash
# 1) 운영처럼 컨테이너마다 CPU를 2개로 제한하고, 자바 메모리 분석(NMT)을 켠다. 이 파일은 커밋하지 않는다.
#    JAVA_TOOL_OPTIONS에는 compose.prod.yaml의 값을 그대로 쓰고 끝에 NMT만 더한다.
cat > measure.override.yaml <<'EOF'
services:
  app:
    cpus: 2
    environment:
      JAVA_TOOL_OPTIONS: <compose.prod.yaml의 값> -XX:NativeMemoryTracking=summary
  mysql: { cpus: 2 }
  caddy: { cpus: 2 }
EOF
docker compose -f compose.prod.yaml -f measure.override.yaml up -d --build

# 2) 부하 프로그램을 Caddy와 같은 네트워크 안에서 돌린다. 윈도우의 포트 연결을 거치지 않아서, 연결이 수천 개여도 PC 쪽이 먼저 막히지 않는다.
docker run --rm --network container:what-to-eat-prod-caddy-1 -v "$(pwd)/loadtest/build/libs:/work" -w /work \
  eclipse-temurin:25-jre java -jar loadtest.jar --target https://localhost --insecure \
  --scenario idle --steps 500,1000,2000 --hold-seconds 90 --clients 16

# 3) 단계마다 지켜보는 동안 잰다. 앱 이미지(JRE)에는 jcmd가 없어서, JDK 컨테이너를 앱과 같은 프로세스 공간에 붙인다(앱 사용자 999).
jcmd() { docker run --rm --pid=container:what-to-eat-prod-app-1 --user 999:999 eclipse-temurin:25-jdk jcmd 1 "$@"; }
jcmd GC.run                                  # GC를 한 번 돌려 죽은 객체를 치운다
jcmd GC.heap_info                            # Tenured의 used가 힙에 살아 있는 객체
jcmd VM.native_memory summary                # 힙 밖 메모리를 항목별로
jcmd GC.class_histogram | head -25           # 힙을 무엇이 차지하는지
docker exec what-to-eat-prod-app-1 cat /sys/fs/cgroup/memory.current   # 컨테이너 메모리(바이트). caddy, mysql도 같다
docker exec what-to-eat-prod-caddy-1 wget -qO- http://127.0.0.1:2019/metrics | grep -E "^go_(goroutines|memstats_heap_inuse_bytes) "
```

- 윈도우의 Git Bash에서는 경로가 바뀌지 않게 명령 앞에 `MSYS_NO_PATHCONV=1`을 붙이고, `$(pwd)` 대신 `$(pwd -W)`를 쓴다.
- 예전 리허설에서 만든 DB 볼륨이 남아 있고 `.env`의 비밀번호가 그때와 다르면 앱이 DB에 접속하지 못한다. `docker compose -p <다른 이름>`으로 따로 띄우면 기존 볼륨을 건드리지 않는다(그러면 컨테이너 이름도 `<다른 이름>-app-1`처럼 바뀐다).

### 요청 스레드 수 비교하기 (결정 82번에서 쓴 방법)

요청을 처리하는 스레드 수만 바꿔 가며 같은 램프를 돌려 비교한다. 운영 서버처럼 앱, MySQL, Caddy가 CPU 2개를 나눠 쓰게 묶고, 부하 프로그램은 나머지 CPU에서 돌려서 서버 몫의 CPU를 빼앗지 않게 한다. 레포 루트에서 실행한다.

```bash
# 1) 세 컨테이너를 CPU 0, 1번에 묶고, 스레드 수를 환경 변수로 바꿀 수 있게 한다. 이 파일은 커밋하지 않는다.
cat > measure.override.yaml <<'EOF'
services:
  app:
    cpuset: "0,1"
    environment:
      SERVER_TOMCAT_THREADS_MAX: "${THREADS:-10}"
  mysql: { cpuset: "0,1" }
  caddy: { cpuset: "0,1" }
EOF
docker compose -f compose.prod.yaml -f measure.override.yaml up -d --build

# 2) 값마다 앱만 새로 띄운다. 매번 자바가 처음 상태에서 시작해서 조건이 같아진다.
THREADS=200 docker compose -f compose.prod.yaml -f measure.override.yaml up -d --force-recreate --no-deps app

# 3) 램프를 돌리는 동안, 다른 터미널에서 컨테이너 자원을 5초마다 적는다. PIDs가 컨테이너 안의 스레드 수다.
while :; do docker stats --no-stream --format '{{.Name}},{{.CPUPerc}},{{.MemUsage}},{{.PIDs}}' \
  what-to-eat-prod-app-1 what-to-eat-prod-mysql-1 what-to-eat-prod-caddy-1 | sed "s|^|$(date +%s),|"; sleep 4; done > containers.csv

# 4) 부하 프로그램은 CPU 2~11번에서, Caddy와 같은 네트워크 안에서 돌린다.
mkdir -p loadtest/results/threads-200
MSYS_NO_PATHCONV=1 docker run --rm --cpuset-cpus 2-11 --network container:what-to-eat-prod-caddy-1 \
  -v "$(pwd -W)/loadtest/build/libs:/work:ro" -v "$(pwd -W)/loadtest/results/threads-200:/out" -w /work \
  eclipse-temurin:25-jre java -jar loadtest.jar --target https://localhost --insecure \
  --scenario ramp --steps 30,40,60,80,120 --warmup-seconds 20 --step-seconds 60 --out /out
```

- CPU 번호는 Docker Desktop에 CPU가 12개일 때 기준이다. 몇 개인지는 `docker info`의 `CPUs`로 본다.
- 앱을 새로 띄운 직후의 첫 단계(방 30개)는 자바가 코드를 아직 덜 최적화한 상태라 비교에서 뺀다.
- 한 번씩만 재면 값마다의 차이가 실행마다의 차이보다 작을 수 있다. 비교할 값들을 번갈아 가며 여러 번 잰다.

### 앱 두 대로 나눠 보내기 (결정 83번에서 쓴 방법)

배포용 구성에서 앱만 두 대로 늘리고, Caddy가 앱을 고르는 방법을 바꿔 가며 화면 갱신이 제대로 가는지 본다. 결과는 [서버를 늘리는 설계](../docs/scale-out.md#내-pc에서-확인한-것)에 있다. 레포 루트에서 실행하고, jar는 위에서처럼 먼저 만들어 둔다. 실험 파일은 모두 깃에 올리지 않는 `loadtest/results/` 아래에 둔다.

```bash
# 1) 실험용 Caddy 설정 두 개. 어느 앱이 답했는지 응답 헤더(X-Upstream)에 적는다.
mkdir -p loadtest/results/scale-exp/caddy
cat > loadtest/results/scale-exp/caddy/Caddyfile.rr <<'EOF'
{$SITE_ADDRESS} {
	@compressible not path /api/rooms/*/events
	encode @compressible zstd gzip

	# 요청마다 번갈아 보낸다.
	reverse_proxy what-to-eat-prod-app-1:8080 what-to-eat-prod-app-2:8080 {
		lb_policy round_robin
		header_down X-Upstream {http.reverse_proxy.upstream.hostport}
	}
}
EOF
cat > loadtest/results/scale-exp/caddy/Caddyfile.hash <<'EOF'
{$SITE_ADDRESS} {
	@compressible not path /api/rooms/*/events
	encode @compressible zstd gzip

	# 주소(/api/rooms/방코드/...)의 방 코드를 헤더에 넣고, 방 주소가 아니면 사용자가 보낸 같은 이름의 헤더를 지운다.
	@room path_regexp room ^/api/rooms/([A-Za-z0-9]{10})(/|$)
	request_header @room X-Room-Code {re.room.1}
	@notRoom not path_regexp ^/api/rooms/[A-Za-z0-9]{10}(/|$)
	request_header @notRoom -X-Room-Code

	# 방 코드의 해시로 앱을 고른다. 죽은 앱은 상태 확인과 연결 실패로 뺀다.
	reverse_proxy what-to-eat-prod-app-1:8080 what-to-eat-prod-app-2:8080 {
		lb_policy header X-Room-Code
		health_uri /actuator/health
		health_interval 1s
		health_timeout 1s
		fail_duration 10s
		lb_try_duration 5s
		header_down X-Upstream {http.reverse_proxy.upstream.hostport}
	}
}
EOF

# 2) Caddy 컨테이너가 이 설정들을 읽을 수 있게 한다. 경로는 레포 루트 기준이다.
cat > loadtest/results/scale-exp/scale.override.yaml <<'EOF'
services:
  caddy:
    volumes:
      - ./loadtest/results/scale-exp/caddy:/etc/caddy-exp:ro
EOF
dc() { docker compose -f compose.prod.yaml -f loadtest/results/scale-exp/scale.override.yaml "$@"; }

# 3) 띄운다. 처음에는 앱 한 대에 기본 설정이다("한 대").
dc up -d --build

# 4) 앱을 두 대로 늘리고 Caddy 설정을 바꾼다. 떠 있는 컨테이너는 그대로 두고 앱만 하나 더 띄운다.
#    설정은 Caddy를 다시 띄우지 않고 바로 바뀐다. Caddyfile.rr을 읽히면 "번갈아"다.
#    "한 대"로 돌아가려면 --scale app=1로 줄이고 --config /etc/caddy/Caddyfile(기본 설정)을 다시 읽힌다.
dc up -d --scale app=2 --no-recreate
MSYS_NO_PATHCONV=1 docker exec what-to-eat-prod-caddy-1 caddy reload --config /etc/caddy-exp/Caddyfile.hash --adapter caddyfile

# 5) 새 앱이 뜨기까지 10초쯤 기다린 뒤, 어느 앱이 답하는지 본다. 방을 하나 만들고 같은 방 주소를 여러 번 요청한다.
#    "방 코드로"(hash)면 늘 같은 앱이고, "번갈아"(rr)면 요청마다 바뀐다. 방을 여러 개 만들면 두 앱으로 나뉜다.
#    새 앱이 뜨기 전에는 상태 확인에서 빠져 있어서, "방 코드로"여도 모두 app-1로 간다.
code=$(curl -sk -c loadtest/results/scale-exp/cookies.txt -X POST https://localhost/api/rooms | sed -E 's/.*"code":"([^"]+)".*/\1/')
for i in 1 2 3 4; do
  curl -sk -b loadtest/results/scale-exp/cookies.txt -D - -o /dev/null "https://localhost/api/rooms/$code" | grep -i '^x-upstream'
done

# 6) 램프를 돌린다(10명 방 10개, 6분). 결과 폴더 이름만 설정마다 바꾼다.
mkdir -p loadtest/results/scale-exp/hash
MSYS_NO_PATHCONV=1 docker run --rm --network container:what-to-eat-prod-caddy-1 \
  -v "$(pwd -W)/loadtest/build/libs:/work:ro" -v "$(pwd -W)/loadtest/results/scale-exp/hash:/out" -w /work \
  eclipse-temurin:25-jre java -jar loadtest.jar --target https://localhost --insecure \
  --scenario ramp --steps 10 --warmup-seconds 20 --step-seconds 360 --out /out

# 7) 앱 하나를 껐다가 다시 켠다(배포할 때 옛 앱을 끄는 것과 같다).
docker stop what-to-eat-prod-app-2
docker start what-to-eat-prod-app-2

# 8) 끝나면 내린다. 데이터(볼륨)는 남는다.
dc down
```

- 컨테이너 자원은 위의 "요청 스레드 수 비교하기"의 3)처럼 적는다. 앱이 두 대면 `what-to-eat-prod-app-2`도 넣는다.
- 앱을 하나 더 늘려 보려면, `Caddyfile.hash`의 앱 목록에 `what-to-eat-prod-app-3:8080`을 더한 설정을 미리 읽혀 두고 `dc up -d --scale app=3 --no-recreate`로 늘린다. 꺼져 있는 동안은 상태 확인에서 빠져 있다가, 켜지면 그 앱의 몫인 방들이 옮겨 간다.
- 브라우저 실험(지금 접속 중, 시간 초과, 앱 끄고 켜기, 앱 늘리기)은 headless Chrome으로 창마다 쿠키를 따로 둔 측정 스크립트로 했다. 실험용이라 커밋하지 않았다. 손으로 해 보려면 쿠키가 따로인 창(일반 창, 시크릿 창, 다른 브라우저)으로 같은 방에 들어가고, 개발자 도구의 네트워크 탭에서 `events` 요청의 응답 헤더 `X-Upstream`으로 어느 앱에 연결됐는지 본다.

### 요청 수 제한 실험 (결정 84번에서 쓴 방법)

한 곳에서 요청을 퍼붓는 동안 다른 방들이 얼마나 느려지는지, 요청 수 제한을 켜고 끄며 비교한다. 정상 방들은 방마다 다른 곳(IP)에서 들어오는 것처럼 보내고(`--fake-ips`), 그동안 IP 하나에서 요청을 퍼붓는다(`--flood-workers`). 결과는 [docs/load-test.md](../docs/load-test.md#요청-수-제한을-켜고-끈-결과-로컬)에 있다. 레포 루트에서 실행하고, jar는 위에서처럼 먼저 만들어 둔다. 실험 파일은 모두 깃에 올리지 않는 `loadtest/results/` 아래에 둔다.

```bash
# 1) 실험용 Caddy 설정. 84번 때의 deploy/Caddyfile(본문 받아 두기 없음)에 맨 위의 servers 설정만 더한다.
#    사설 IP(이 PC의 Docker)에서 온 요청이 X-Forwarded-For에 적어 보낸 IP를 믿고 앱에 넘긴다.
#    그래서 PC 한 대에서 보내도 앱은 방마다 다른 곳에서 온 요청으로 센다.
#    실제 서버에는 쓰지 않는다. 쓰면 아무나 IP를 꾸며 요청 수 제한을 피할 수 있다.
#    지금 운영 설정과 같게 재려면 reverse_proxy 줄을 "reverse_proxy app:8080 { request_buffers 4KiB }"로 바꾼다(결정 85번).
mkdir -p loadtest/results/ratelimit-exp
cat > loadtest/results/ratelimit-exp/Caddyfile <<'EOF'
{
	servers {
		trusted_proxies static private_ranges
	}
}

{$SITE_ADDRESS} {
	@compressible not path /api/rooms/*/events
	encode @compressible zstd gzip

	reverse_proxy app:8080
}
EOF

# 2) Caddy가 이 설정을 읽게 하고, 앱을 CPU 2개로 묶는다(운영 서버의 CPU가 2개라서). 이 파일도 커밋하지 않는다.
cat > loadtest/results/ratelimit-exp/compose.override.yaml <<'EOF'
services:
  app:
    cpus: 2
  caddy:
    volumes:
      - ./loadtest/results/ratelimit-exp/Caddyfile:/etc/caddy/Caddyfile:ro
EOF
dc() { docker compose -f compose.prod.yaml -f loadtest/results/ratelimit-exp/compose.override.yaml "$@"; }
dc up -d --build

# 3) 꾸민 IP가 앱까지 가는지 본다. IP 하나로 150번을 한꺼번에 보내면(-Z: curl 하나가 동시에 보낸다)
#    120번 남짓 받아 준 뒤 429가 나오고, 다른 IP는 그래도 받아 준다(404는 없는 방이라서 나오는 정상 응답이다).
#    요청마다 curl을 따로 띄우면 윈도우에서는 느려서, 그사이 토큰이 다시 차 429가 나오지 않을 수 있다.
curl -sk -Z --parallel-max 50 -o /dev/null -w '%{http_code}\n' -H 'X-Forwarded-For: 198.18.0.1' \
  'https://localhost/api/rooms/ZZZZZZZZZZ?n=[1-150]' | sort | uniq -c
curl -sk -o /dev/null -w '%{http_code}\n' -H 'X-Forwarded-For: 198.18.0.2' https://localhost/api/rooms/ZZZZZZZZZZ

# 4) 설정마다 앱만 새로 띄우고 램프를 돌린다. 제한은 셸의 RATE_LIMIT_ENABLED로 켜고 끈다(true/false).
#    퍼붓기 없이 재려면 --flood-workers를 뺀다. 결과 폴더 이름만 설정마다 바꾼다.
RATE_LIMIT_ENABLED=false dc up -d --no-deps --force-recreate app
java -Dstdout.encoding=UTF-8 -jar loadtest/build/libs/loadtest.jar --target https://localhost --insecure \
  --scenario ramp --steps 5 --room-size 10 --fake-ips --warmup-seconds 30 --step-seconds 120 \
  --flood-workers 20 --out loadtest/results/ratelimit-exp/off-flood-1

# 5) 끝나면 내린다. 데이터(볼륨)는 남는다.
dc down
```

- 컨테이너 자원은 위의 "요청 스레드 수 비교하기"의 3)처럼 5초마다 적는다.
- 퍼붓는 동안 앱의 요청 스레드가 무엇을 기다리는지는 위의 "메모리 나눠 보기"의 `jcmd Thread.print`로 보고, DB에서 잠금을 기다리는 트랜잭션 수는 `docker exec what-to-eat-prod-mysql-1 sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" -N -e "SELECT trx_state, COUNT(*) FROM information_schema.innodb_trx GROUP BY trx_state"'`로 본다. 비밀번호는 컨테이너 안의 환경 변수로만 쓰고 화면에 띄우지 않는다.
- 부하 프로그램과 서버가 같은 PC에서 돈다. 퍼붓는 동안에는 "부하 보내는 쪽 CPU"가 크게 오르는데, 이 값에는 서버 몫도 섞여 있다.

## 옵션

| 옵션 | 뜻 | 기본값 |
|---|---|---|
| `--target` | 부하를 보낼 서비스 주소 (꼭 줘야 한다) | |
| `--scenario` | `one-game`, `ramp`, `idle` | `one-game` |
| `--room-size` | 방 하나의 인원(방장 포함, 2~50) | ramp 10, 나머지 50 |
| `--steps` | ramp는 단계마다 방 수, idle은 단계마다 연결 수. 쉼표로 나누고 점점 커져야 한다 | ramp `10,20,40,80,160`, idle `500,1000,2000,4000` |
| `--warmup-seconds` | ramp: 방을 늘린 뒤 재기 전에 기다리는 시간 | 30 |
| `--step-seconds` | ramp: 한 단계를 재는 시간 | 180 |
| `--hold-seconds` | idle: 연결을 늘린 뒤 지켜보는 시간 | 60 |
| `--think-ms` | 버튼을 누르기 전에 생각하는 시간(최소-최대, 밀리초) | `1000-5000` |
| `--clients` | HTTP 클라이언트 수. 클라이언트마다 네트워크를 읽는 스레드가 하나라서 여러 개에 나눠 맡긴다 | 8 |
| `--stop-update-p95-ms` | ramp: p95가 이보다 길어지면 멈춘다 | 10000 |
| `--out` | 결과 CSV를 남길 폴더 | `results` |
| `--insecure` | 서버 인증서를 검사하지 않는다 (리허설용) | |
| `--fake-ips` | 방마다 다른 곳(IP)에서 보내는 것처럼 `X-Forwarded-For`를 붙인다. 같은 방의 요청은 늘 같은 IP로 보낸다. 앞단(Caddy)이 이 헤더를 믿게 바꾼 실험에서만 효과가 있다(아래 "요청 수 제한 실험") | |
| `--flood-workers` | ramp: 도는 동안 한 곳(IP 하나)에서 요청을 쉬지 않고 퍼붓는 스레드 수. 퍼붓는 요청은 따로 세서 단계마다 한 줄로 보여 준다 | 0 (퍼붓지 않음) |

끝날 때 종료 코드로 결과를 알린다: 통과 기준을 모두 지켰으면 0, 기준을 넘은 단계가 있으면 1, 옵션이 잘못됐으면 2.

## 결과 파일

- `<시나리오>-<시각>.csv`: 단계마다 한 줄 (응답 시간, 화면 갱신, 에러, 부하 보내는 쪽 CPU 등)
- `<시나리오>-<시각>-requests.csv`: 단계마다 요청 종류별 한 줄
- 시각은 UTC다. 서버에서 같은 시간에 잰 자원 사용량(아래 server-stats.sh)과 맞춰 본다.
- `results/`는 깃에 올리지 않는다. 문서에 쓸 결과만 골라 `docs/load-test/`로 옮긴다.

## 서버 자원 재기 (server-stats.sh)

부하를 주는 동안 서버의 CPU와 메모리를 서버에서 따로 잰다.

```bash
# 서버에서 (테스트를 시작하기 전에 띄운다)
nohup sh server-stats.sh ~/loadtest-stats 5 > /dev/null 2>&1 &
# 테스트가 끝나면
pkill -f server-stats.sh
```

- `containers.csv`: 컨테이너(app, mysql, caddy)마다 CPU, 메모리, 네트워크 (`docker stats`). CPU는 코어 하나를 100%로 센다.
- `host.csv`: 서버 전체 CPU(user, system, idle, iowait, steal)와 남은 메모리 (`vmstat`).
- 내 PC에서 `ssh 서버 'pkill -f server-stats.sh'`처럼 명령 한 줄로 보낼 때는 `pkill -f '[s]erver-stats.sh'`로 쓴다. 그 명령을 실행하는 서버 쪽 셸도 `server-stats.sh`라는 글자를 품고 있어서, 그대로 쓰면 그 셸까지 같이 꺼진다.

## 그래프 그리기 (draw_charts.py)

[docs/load-test.md](../docs/load-test.md)의 그래프는 결과 CSV에서 그린다. 부하 테스트 프로그램과 따로, 문서용 그래프만 그리는 Python 스크립트다(matplotlib 필요).

```bash
pip install matplotlib
# 처음 잰 결과 (그래프 3개)
python draw_charts.py ../docs/load-test/ramp-20261221-014938.csv \
  ../docs/load-test/server-stats-20261221T0133Z/host.csv ../docs/load-test 01:59:36=164 02:03:01=28
# 메모리를 고친 뒤 잰 결과 (그래프 2개, 파일 이름 끝에 -after)
python draw_charts.py ../docs/load-test/ramp-20261221-065914.csv \
  ../docs/load-test/server-stats-20261221T0657Z/host.csv ../docs/load-test --after
```

`01:59:36=164`처럼 쓴 인자는 502가 몰린 시각(UTC)과 건수다. Caddy 로그에서 센다. `--after`를 붙이면 처음 그래프와 견줄 응답 시간과 서버 CPU 그래프만 그리고, 파일 이름 끝에 `-after`를, 제목 앞에 "메모리를 고친 뒤"를 붙인다.

## 운영 서버에 부하를 줄 때 지킬 것

- **부하는 다른 컴퓨터에서 보낸다.** 서버 안에서 보내면 부하 보내는 일이 서버 CPU를 나눠 써서 결과가 틀어지고, 내 PC에서 보내면 한국과 시드니 사이의 왕복 시간이 섞인다. 그래서 같은 지역(시드니)에 임시 EC2를 띄워서 보내고, 끝나면 지운다.
- **요청 수 제한을 끄고 하고, 끝나면 바로 다시 켠다.** 부하 보내는 컴퓨터 한 대는 IP 하나라서, 켜 두면 1초에 10개만 받고 나머지는 429로 거절된다([결정 84번](../docs/decisions.md#84-요청-수-제한)).
  - 끄기: 서버의 `.env`에 `RATE_LIMIT_ENABLED=false`를 적고, 앱만 다시 띄운다(`docker compose -f compose.prod.yaml up -d app`). 앱이 다시 뜨는 동안 잠깐 끊긴다.
  - 켜기: 그 줄을 지우고 같은 명령으로 다시 띄운다. 꺼 둔 동안은 실제 사용자도 제한 없이 쓸 수 있다.
- 부하 보내는 컴퓨터는 열 수 있는 파일 수를 늘린다(`ulimit -n 65536`). 연결 하나가 파일 하나를 쓴다.
- t4g는 버스트 인스턴스다. CPU 크레딧이 남아 있는 동안만 기준보다 높은 성능을 낸다. 테스트 전후에 크레딧(CPUCreditBalance)을 보고, 결과가 크레딧이 있을 때의 값이라는 것을 같이 적는다.
- 사용자가 적은 시간에 하고, 시작과 끝 시각(UTC)을 적어 둔다.
- 테스트 동안 서버 메모리를 지켜보다가, 위험하면 부하를 바로 멈춘다. 2026-12-21 처음 잴 때는 앱의 스왑이 600MB를 넘거나, 컨테이너가 메모리 부족으로 죽거나, 서버의 남은 메모리와 스왑을 더한 것이 600MB 아래로 내려가면 부하 보내는 프로그램을 끄게 했다.
  - 메모리 설정을 고친 뒤([기술 결정 80번](../docs/decisions.md#80-메모리-한도-다시-나누기-79번에서-찾은-502-고치기))에는 앱이 스왑을 쓰지 못하므로 기준을 바꿨다. 서버의 남은 메모리(MemAvailable)가 두 번 연속 150MB 아래로 내려가거나, MySQL의 스왑이 200MB를 넘거나, 앱 컨테이너가 다시 켜지면 끄게 했다. Caddy가 한도를 넘어 다시 켜지는 것은 연결 수 테스트에서 일부러 확인하려던 것이라 기준에 넣지 않았다.
- 끝나면 테스트 동안 만든 방을 DB에서 바로 지운다. 사용 통계([결정 86번](../docs/decisions.md#86-사용-통계-방을-지우기-전에-숫자-요약만-남기기))에 섞이지 않게 하기 위해서다. 지우기 전까지는 아직 있는 방으로 통계에 보이고, 7일이 지나도록 두면 앱의 방 정리가 통계용 요약을 남긴다. 방법은 [docs/load-test.md](../docs/load-test.md#테스트로-생긴-방-지우기)에 있다.
- 서버 주소와 IP는 깃에 올리는 문서와 결과 파일에 적지 않는다.

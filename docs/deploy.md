# 배포하기

AWS 서버(EC2) 한 대에 Docker Compose로 앱, MySQL, Caddy를 띄운다. 처음 배포는 이 문서를 따라 직접 한다.

- 1~2번(구성, 리허설)은 실제로 해 보고 적었다.
- 3~8번(AWS부터)은 아직 해 보지 않은 계획이다. 처음 배포하면서 같이 확인하고, 다른 점은 이 문서를 고친다.
- 고른 이유는 [기술 결정 62~64번](decisions.md#62-배포-구성-서버-한-대에-이미지-하나와-caddy)에 있다.

## 1. 구성

```
브라우저 ──HTTPS(443)──▶ Caddy ──HTTP──▶ 앱(Spring Boot, 8080) ──▶ MySQL(3306)
                         └── EC2 서버 한 대 안의 Docker 컨테이너 3개 ──┘
```

- **Caddy**: 앱 앞에서 요청을 먼저 받아 앱으로 넘겨 주는 "문지기"(리버스 프록시)다.
  - HTTPS 인증서를 Let's Encrypt에서 자동으로 받고, 만료되기 전에 자동으로 갱신한다.
  - 밖에서 들어올 수 있는 곳은 Caddy(80, 443)뿐이다. 앱과 MySQL은 서버 안에서만 보인다.
- **앱**: 프론트(React) 빌드 결과를 jar 안에 넣은 이미지 하나다(`Dockerfile`). 화면도 API도 앱이 내보낸다.
- **MySQL**: 데이터는 Docker 볼륨(`mysql-data`)에 남는다. 컨테이너를 지우고 다시 만들어도 데이터는 그대로다.

| 파일 | 하는 일 |
|---|---|
| `Dockerfile` | 프론트 빌드 → 백엔드 빌드 → 실행용 이미지 |
| `.dockerignore` | 이미지에 보낼 파일 고르기(`.env` 같은 비밀 정보는 빠진다) |
| `compose.prod.yaml` | 앱, MySQL, Caddy를 함께 띄우는 설정 |
| `deploy/Caddyfile` | HTTPS와 앱 연결, 압축 설정 |
| `.env` (깃에 없음) | 비밀번호와 도메인. 서버에서 직접 만든다 |

## 2. 내 컴퓨터에서 리허설

서버에 올리기 전에, 배포와 똑같은 구성으로 내 컴퓨터에 띄워 본다. 레포 루트의 `.env`를 그대로 쓴다(`SITE_ADDRESS`를 비워 두면 localhost).

```bash
# 띄우기(이미지를 새로 만든다. 처음에는 1~2분 걸린다)
docker compose -f compose.prod.yaml up -d --build

# 상태 보기: app, caddy, mysql이 모두 running이어야 한다
docker compose -f compose.prod.yaml ps

# 앱 로그 보기("Started WhatToEatApplication"이 나오면 준비 끝). Ctrl+C로 빠져나온다
docker compose -f compose.prod.yaml logs -f app
```

브라우저에서 https://localhost 를 연다.
- "연결이 비공개로 설정되어 있지 않습니다" 경고가 나오면 "고급 → localhost(으)로 이동"을 누른다.
- 경고가 나오는 이유: localhost에는 공인 인증서를 받을 수 없어서, Caddy가 스스로 만든 인증서를 쓰기 때문이다. 서버에서 도메인을 쓰면 나오지 않는다.
- 다른 참여자가 필요하면 엣지나 크롬 시크릿 창에서 방 링크를 연다.

```bash
# 내리기(데이터는 남는다)
docker compose -f compose.prod.yaml down

# 데이터까지 지우기(리허설 데이터를 지울 때만)
docker compose -f compose.prod.yaml down -v
```

- 개발용 MySQL(`compose.yaml`)과는 프로젝트 이름이 달라서 컨테이너와 데이터가 섞이지 않는다.
- 리허설은 80, 443 포트를 쓴다. 다른 프로그램이 쓰고 있으면 뜨지 않는다.

## 3. AWS 계정 만들기 (처음 배포할 때 같이 한다)

- **가입은 이 단계를 시작할 때 한다.** 무료 플랜(크레딧 최대 $200)은 가입한 날부터 6개월이 지나거나 크레딧을 다 쓰면 끝난다.
- 준비물: 이메일, 휴대폰 번호, 해외 결제가 되는 카드
- 가입하자마자 할 일:
  1. 루트 계정에 2단계 인증(MFA)을 켠다. 루트 계정을 빼앗기면 모든 것을 잃는다.
  2. 예산 알림을 만든다. 정한 금액을 넘으면 메일이 오게 해서, 모르는 사이에 요금이 나오는 것을 막는다.
  3. 콘솔 홈의 크레딧 활동 5개를 한다(하나에 $20). 무료 플랜이 6개월을 채우려면 $200이 필요하다.

## 4. 서버(EC2) 만들기 (처음 배포할 때 같이 한다)

| 항목 | 고를 것 | 이유 |
|---|---|---|
| 지역(리전) | 아시아 태평양(서울) | 사용자가 한국에 있다 |
| 운영체제 | Ubuntu Server 24.04 LTS, 64비트(Arm) | 자료가 많고 오래 지원한다. t4g는 Arm 서버다 |
| 서버 크기 | t4g.small(메모리 2GB) | 앱, MySQL, Caddy를 합쳐 약 520MB를 쓴다. 이미지를 서버에서 만들 때 메모리가 더 필요하다 |
| 디스크 | 30GB, gp3 | 이미지와 빌드 캐시가 몇 GB를 차지한다 |
| 키 페어 | 새로 만들고 `.pem` 파일을 안전한 곳에 보관 | 서버에 접속하는 열쇠다. 잃어버리면 다시 받을 수 없다 |
| 보안 그룹(방화벽) | SSH(22): 내 IP만 / HTTP(80), HTTPS(443): 모든 곳 / UDP 443: 모든 곳(선택) | 접속은 나만, 서비스는 모두에게. UDP 443은 HTTP/3용이고, 막혀 있어도 HTTPS로 동작한다 |
| 탄력적 IP | 하나 만들어 서버에 연결 | 서버를 껐다 켜도 주소가 바뀌지 않는다. 도메인이 이 주소를 가리킨다 |

## 5. 서버 준비 (처음 한 번)

```bash
# 내 컴퓨터에서 서버에 접속한다(키 파일 경로와 탄력적 IP는 내 것으로)
ssh -i 키파일.pem ubuntu@탄력적IP

# 스왑 2GB: 메모리가 모자랄 때 디스크를 잠깐 메모리처럼 쓴다(이미지를 서버에서 만들 때 필요)
sudo fallocate -l 2G /swapfile
sudo chmod 600 /swapfile
sudo mkswap /swapfile
sudo swapon /swapfile
echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab
```

Docker는 [공식 문서의 Ubuntu 설치 순서](https://docs.docker.com/engine/install/ubuntu/)대로 설치한다. 설치 명령은 그때 문서와 맞춰 본다. 설치한 뒤에는 `sudo usermod -aG docker ubuntu`를 실행하고, 다시 접속하면 `sudo` 없이 `docker`를 쓸 수 있다.

```bash
# 코드 받기(공개 레포라 로그인이 필요 없다)
git clone https://github.com/gundoan/what-to-eat.git
cd what-to-eat

# 비밀 정보 파일 만들기: 견본을 복사하고 값을 채운다
cp .env.example .env
nano .env
```

`.env`에 채울 값:
- `DB_PASSWORD`, `DB_ROOT_PASSWORD`: 서버에서 `openssl rand -base64 24`로 만든 긴 무작위 문자열(두 개를 따로 만든다). 로컬 비밀번호를 그대로 쓰지 않는다.
- `SITE_ADDRESS`: 산 도메인(예: `example.com`)
- `DB_HOST`, `DB_PORT`, `COOKIE_SECURE`: 배포에서는 쓰지 않는다(`compose.prod.yaml`이 정한다).

## 6. 도메인 연결과 띄우기

1. 도메인을 산 곳(DNS 설정)에서 A 레코드를 만들어 도메인이 탄력적 IP를 가리키게 한다. 퍼지는 데 몇 분에서 몇 시간이 걸린다.
2. 서버에서 띄운다.

   ```bash
   docker compose -f compose.prod.yaml up -d --build
   docker compose -f compose.prod.yaml logs -f caddy   # "certificate obtained successfully"가 나오면 HTTPS 준비 끝
   ```
3. `https://도메인`을 열어 확인한다. 그다음 [직접 테스트 체크리스트](manual-test.md)의 "배포한 뒤 확인"을 한다.

## 7. 새 코드로 바꾸기(다시 배포)

```bash
cd what-to-eat
git pull
docker compose -f compose.prod.yaml up -d --build
```

- 바뀐 서비스만 다시 만든다. 앱이 다시 뜨는 동안(로컬에서 약 13초) 열려 있던 화면에는 "연결이 끊겨서 다시 연결하는 중이에요..."가 보였다가 스스로 다시 연결된다.
- 나중에는 main에 머지하면 자동으로 배포되게 바꾼다(CI/CD).

## 8. 자주 쓰는 명령

```bash
docker compose -f compose.prod.yaml ps              # 상태
docker compose -f compose.prod.yaml logs -f app     # 앱 로그(Ctrl+C로 나가기)
docker compose -f compose.prod.yaml restart app     # 앱만 다시 켜기
docker stats --no-stream                            # 컨테이너별 메모리와 CPU
free -h                                             # 서버 전체 메모리와 스왑
df -h                                               # 디스크
docker system prune                                 # 안 쓰는 이미지와 빌드 캐시 지우기(디스크가 찰 때)
```

## 문제가 생기면

| 증상 | 확인할 것 |
|---|---|
| HTTPS가 안 된다(인증서를 못 받음) | 도메인이 탄력적 IP를 가리키는지(`nslookup 도메인`), 보안 그룹에 80과 443이 열려 있는지, `logs caddy`의 오류 |
| 앱이 계속 다시 켜진다 | `logs app`. 메모리가 모자라면 `docker stats`와 `free -h`로 확인 |
| 링크를 열면 빈 화면 | 브라우저 개발자 도구의 네트워크 탭에서 404가 난 파일 확인. 새로 배포한 직후라면 새로고침 |
| 접속이 안 된다 | 서버가 켜져 있는지(AWS 콘솔), `docker compose ps`가 모두 running인지 |

# 배포하기

AWS 서버(EC2) 한 대에 Docker Compose로 앱, MySQL, Caddy를 띄운다. 처음 배포는 이 문서를 따라 직접 한다.

- 1~6번(구성, 리허설, AWS 가입, 서버 만들기, 접속, 서버 준비)은 실제로 해 보고 적었다. 3~4번은 2026-11-29~30에, 5~6번은 2026-12-07에 했다.
- 6번의 7)(로그를 journald에 남기기)은 나중에 더한 것으로, 2026-12-30에 운영 중인 서버에 적용해 보고 적었다.
- 7번(도메인 연결과 띄우기)은 2026-12-09에 임시 주소로 먼저 띄워 보고, 2026-12-29에 도메인(votewhattoeat.com)으로 실제로 해 보고 고쳐 적었다.
- 10번(서버가 멈추면 알림 받기)은 2026-12-29~30에 실제로 설정하고, 앱을 일부러 두 번 멈춰 보고 적었다.
- 처음 배포에서 AWS 콘솔 작업은 사용자가, 서버 명령은 Claude가 실행했다(CLAUDE.md).
- 어디까지 했는지는 맨 아래 [처음 배포 기록](#처음-배포-기록)에 적는다. 쉬었다가 다시 시작할 때 여기부터 본다.
- 고른 이유는 [기술 결정 62~67번](decisions.md#62-배포-구성-서버-한-대에-이미지-하나와-caddy), [87번](decisions.md#87-도메인-연결-votewhattoeatcom-cloudflare는-dns만), [89번](decisions.md#89-서버가-멈추면-알림-받기-uptimerobot-무료로-밖에서-확인), [90번](decisions.md#90-로그-남기기-컨테이너-로그를-서버의-journald에-4주-동안)에 있다.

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
| `deploy/journald.conf` | 서버의 시스템 로그(journald) 보관 기간과 용량. 컨테이너 로그도 여기에 남긴다(6번의 7)) |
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

## 3. AWS 가입

2026년 9월부터 AWS의 가입 화면과 무료 플랜 규칙이 바뀌었다. 아래는 2026-11-29~30에 실제로 가입하면서 본 것이다.

- **준비물**: 이메일(구글 계정으로도 가입할 수 있다), 휴대폰 번호, 해외 결제가 되는 카드, 주소 같은 연락처 정보
  - 무료 플랜에서는 돈이 나가지 않는다. 카드는 본인 확인과, 나중에 유료로 바꿀 때를 위해 받는다.
- **새 AWS 화면의 개념**
  - 가입하면 "프로젝트"가 하나 생긴다. 이름은 자동으로 정해진다(예: Fresh Canvas). 프로젝트 하나가 AWS 계정 하나다.
  - 예전의 "루트 사용자"가 없다. 로그인과 보안 설정은 settings.aws.com에서 한다.
  - 구글 계정으로 로그인하면 구글의 2단계 인증이 AWS 로그인도 지켜 준다. 그래서 구글 계정의 2단계 인증과 복구 정보를 챙긴다.
- **무료 플랜**
  - 가입하면 크레딧 $100을 준다. 콘솔 홈의 "AWS 살펴보기 → AWS 크레딧 받기"에서 활동(하나에 $20)을 하면 $100까지 더 준다.
  - 가입한 날부터 6개월(182일)이 지나거나 크레딧을 다 쓰면 끝난다. 끝나면 계정이 닫히고, 90일 안에 유료 플랜으로 바꾸면 이어서 쓸 수 있다. 무료 플랜인 동안에는 요금이 청구되지 않는다.
  - 지출 한도(정한 금액을 넘으면 멈추기)는 유료 플랜에서만 걸 수 있다. 무료 플랜에서는 예산 알림(메일)을 만든다.
- **지역(리전)**
  - 가입할 때 적은 나라로 정해지고, 무료 플랜에서는 바꿀 수 없다. 한국으로 가입하면 **아시아 태평양(시드니) ap-southeast-2**다. settings.aws.com의 "추가 정보"에서 확인한다.
  - 서울을 쓰려면 유료 플랜으로 바꾸고 "고급 기능"을 켜야 한다. 되돌릴 수 없다. 우리는 5~6개월쯤 유료로 바꿀 때 서울로 옮긴다([결정 65번](decisions.md#65-배포-지역-지금은-시드니-유료로-바꿀-때-서울로)).
- **가입하자마자 한 것: 크레딧 활동**
  1. 예산 만들기(AWS Budgets): 정한 금액을 넘으면 메일이 온다. 만든 뒤 활동이 "완료"로 바뀌기까지 시간이 조금 걸린다.
  2. Lambda, DynamoDB, Bedrock: 화면 안내대로 한다.
  3. EC2 연습 서버: 기본값(t3.micro)으로 만들고, 활동이 "완료"로 바뀌면 지운다(인스턴스 상태 → 인스턴스 종료).
     - 지운 서버는 1시간쯤 "종료됨"으로 목록에 남다가 사라진다.
     - EC2 → 볼륨에 남은 디스크가 없는지 확인한다. 서버 없이 남은 디스크에도 돈이 나간다.
  - 5개를 하면 상한($100)이라 6번째(RDS)는 하지 않았다.

## 4. 서버(EC2) 만들기

EC2 → 인스턴스 → "인스턴스 시작"에서 아래처럼 골랐다(2026-11-30). 고른 이유는 [결정 66번](decisions.md#66-서버를-만들-때-정한-설정)에 있다.

| 항목 | 고른 것 | 이유 |
|---|---|---|
| 지역 | 아시아 태평양(시드니) | 무료 플랜이라 정해져 있다(3번) |
| 이름 | `what-to-eat` | |
| 운영체제 | Ubuntu Server 24.04 LTS, 64비트(Arm) | 자료가 많고 오래 지원한다. t4g는 Arm 서버라서, Arm을 골라야 목록에 나온다 |
| 서버 크기 | t4g.small(2 vCPU, 메모리 2GB). 시드니에서 시간당 $0.0212 | 앱, MySQL, Caddy를 합쳐 약 520MB를 쓴다. 이미지를 서버에서 만들 때 메모리가 더 필요하다. "프리 티어 사용 가능"은 무료 플랜에서 쓸 수 있다는 뜻이고, 쓴 만큼 크레딧에서 빠진다 |
| 키 페어 | "새 키 페어 생성": 이름 `what-to-eat-key`, 유형 ED25519, 형식 .pem | 서버에 접속하는 열쇠다. 만들면 바로 내려받아지고, 다시 받을 수 없다 |
| 네트워크 설정 | "보안 그룹 생성". SSH 허용: **내 IP** / 인터넷에서 HTTPS 허용 / 인터넷에서 HTTP 허용 | SSH의 기본값은 "위치 무관(0.0.0.0/0)"이라 바꿔야 한다. 노란 경고는 HTTP, HTTPS를 모두에게 열어서 나오는 것이라 그대로 둔다. UDP 443(HTTP/3)을 여는 칸은 없어서 열지 않았다. 없어도 HTTPS로 동작한다 |
| 스토리지 | 30GiB, gp3, 암호화하지 않음. 파일 시스템 "없음" | 이미지와 빌드 캐시가 몇 GB를 차지한다. "인스턴스 저장소 볼륨" 안내는 t4g에 해당하지 않아서 무시한다 |
| 고급 세부 정보 | 종료 방지: **활성화**. 나머지는 기본값(IAM 인스턴스 프로파일 없음, 종료 동작 "중지", 크레딧 사양 "무제한", 메타데이터 "V2만 해당") | 크레딧 사양은 첫 배포가 끝나면 "표준"으로 바꾼다(7번) |
| "기본 AWS 서비스 액세스 활성화" | 체크하지 않음 | 서버가 쓰는 AWS 서비스가 없다 |

- 다 고르고 "인스턴스 시작"을 누르면 몇 초 뒤 "성공"이 나온다. 서버가 실제로 켜지기까지는 몇 분 더 걸린다. 인스턴스 목록에서 "실행 중"과 상태 검사 "3/3 검사 통과"가 보이면 준비된 것이다.
- **내려받은 키 파일**은 사용자 폴더의 `.ssh`로 옮긴다. 프로젝트 폴더에 두지 않고(`.gitignore`가 `*.pem`을 막아 두긴 했다), 누구에게도 보내지 않는다.

  ```powershell
  New-Item -ItemType Directory -Force "$env:USERPROFILE\.ssh"
  Move-Item "$env:USERPROFILE\Downloads\what-to-eat-key.pem" "$env:USERPROFILE\.ssh\"
  ```

**탄력적 IP(고정 주소) 붙이기**
1. EC2 → 네트워크 및 보안 → 탄력적 IP → "탄력적 IP 주소 할당" → 기본값 그대로 "할당". 한 번만 누른다. 서버에 붙이지 않은 IP에도 돈이 나간다.
2. 만든 IP 선택 → "작업" → "탄력적 IP 주소 연결" → 리소스 유형 "인스턴스", 인스턴스 `what-to-eat` → "연결"
- 서버를 껐다 켜도 주소가 바뀌지 않는다. 도메인이 이 주소를 가리킨다.

**한국어 화면에서 헷갈리는 말**
- "인스턴스 **종료**" = 서버 **삭제**(디스크와 데이터까지). 종료 방지를 켜 두면 막힌다.
- "인스턴스 **중지**" = 서버 끄기. "인스턴스 시작"으로 다시 켤 수 있다.

**비용**(시드니, 서버를 계속 켜 둘 때)

| 항목 | 한 달 |
|---|---|
| 서버 t4g.small(시간당 $0.0212) | 약 $15.5 |
| 공인 IP(탄력적 IP, 시간당 $0.005) | 약 $3.7 |
| 디스크 gp3 30GB | 약 $2.9 |
| **합계** | **약 $22**(하루 약 $0.72) |

- 크레딧을 다 받았다면($200), 6개월 동안 약 $132를 쓴다.
- 서버를 "중지"해 두면 서버 값은 나가지 않는다. 공인 IP와 디스크 값(하루 약 $0.2)은 계속 나간다.

## 5. 내 컴퓨터에서 서버에 접속하기(SSH)

Windows의 PowerShell에서 한다. Windows에는 ssh가 들어 있다.

```powershell
ssh -i "$env:USERPROFILE\.ssh\what-to-eat-key.pem" ubuntu@탄력적IP
```

- 처음 한 번은 `Are you sure you want to continue connecting (yes/no/[fingerprint])?`가 나온다. 처음 보는 서버라 믿고 접속할지 묻는 것이다. `yes`를 친다.
  - 같은 서버인데 이 질문이 또 나오거나 `WARNING: REMOTE HOST IDENTIFICATION HAS CHANGED`가 보이면, 접속하지 말고 이유를 먼저 확인한다.
- 맨 아래 줄이 `ubuntu@ip-172-31-…:~$`로 바뀌면 접속된 것이다. 이제부터 치는 명령은 서버에서 실행된다. 나올 때는 `exit`.
- 주문한 서버가 맞는지 확인한다(읽기만 하는 명령).

  ```bash
  uname -m     # aarch64 → Arm 서버
  free -h      # Mem의 total이 약 1.8Gi → 메모리 2GB
  df -h /      # Size가 약 29G → 디스크 30GB
  ```

| 안 될 때 나오는 말 | 할 일 |
|---|---|
| `Permission denied (publickey)` | 키 파일 경로와 `ubuntu@` 부분을 확인한다 |
| `Connection timed out` | 집 IP가 바뀌었거나 다른 곳의 인터넷이다. EC2 → 보안 그룹 → 서버의 보안 그룹 → 인바운드 규칙 편집 → SSH의 소스를 "내 IP"로 다시 고르고 저장한다 |
| `UNPROTECTED PRIVATE KEY FILE` 또는 `bad permissions` | 키 파일을 나만 읽을 수 있게 고친다(아래 명령) |

```powershell
icacls "$env:USERPROFILE\.ssh\what-to-eat-key.pem" /inheritance:r /grant:r "$($env:USERNAME):(R)"
```

- 사용자 폴더에 내려받은 파일은 보통 나, 시스템, 관리자만 읽을 수 있어서 이 명령 없이도 접속된다. 2026-12-07에도 그대로 접속됐다.
- 명령 하나만 서버에서 실행하고 돌아올 수도 있다. 처음 접속의 `yes` 확인도 저절로 하려면 `-o StrictHostKeyChecking=accept-new`를 붙인다(Claude가 이렇게 접속했다).

  ```powershell
  ssh -i "$env:USERPROFILE\.ssh\what-to-eat-key.pem" -o StrictHostKeyChecking=accept-new ubuntu@탄력적IP "uname -m; free -h; df -h /"
  ```

## 6. 서버 준비 (처음 한 번)

5번처럼 서버에 접속한 상태에서 한다. 2026-12-07에 이 순서대로 했다.

**1) 업데이트와 다시 켜기**

```bash
# 설치된 프로그램을 최신으로 올린다. 보라색 선택 창이 나오면 그대로 Enter를 누른다
sudo apt update
sudo apt upgrade -y
# 새 커널이 들어왔으면 다시 켠다. 잠시 뒤 다시 접속한다
sudo reboot
```

- 2026-12-07: 6개를 올리고 6개를 새로 설치했다(54초). 새 커널이 들어와서 다시 켰고, 19초 뒤 다시 접속됐다.

**2) 스왑 2GB**: 메모리가 모자랄 때 디스크를 잠깐 메모리처럼 쓴다(이미지를 서버에서 만들 때 필요).

```bash
sudo fallocate -l 2G /swapfile
sudo chmod 600 /swapfile
sudo mkswap /swapfile
sudo swapon /swapfile
echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab
swapon --show   # /swapfile 2G가 보이면 된다
```

**3) Docker 설치**: [공식 문서의 Ubuntu 설치 순서](https://docs.docker.com/engine/install/ubuntu/)("Install using the apt repository")를 따른다. 아래는 2026-12-07의 문서 그대로다. 다음에 할 때는 문서와 다시 맞춰 본다.

```bash
# Docker의 apt 저장소 등록(저장소 설정 파일은 docker.sources 형식)
sudo apt update
sudo apt install ca-certificates curl
sudo install -m 0755 -d /etc/apt/keyrings
sudo curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
sudo chmod a+r /etc/apt/keyrings/docker.asc
sudo tee /etc/apt/sources.list.d/docker.sources <<EOF
Types: deb
URIs: https://download.docker.com/linux/ubuntu
Suites: $(. /etc/os-release && echo "${UBUNTU_CODENAME:-$VERSION_CODENAME}")
Components: stable
Architectures: $(dpkg --print-architecture)
Signed-By: /etc/apt/keyrings/docker.asc
EOF
sudo apt update

# 설치하고 확인
sudo apt install docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
sudo docker run --rm hello-world   # "Hello from Docker!"가 나오면 된다

# ubuntu 사용자가 sudo 없이 docker를 쓰게 한다(다시 접속한 뒤부터)
sudo usermod -aG docker ubuntu
```

- 문서는 먼저 충돌하는 패키지(`docker.io`, `podman-docker` 등)를 지우라고 한다. 새 서버에는 하나도 없었다.
- 2026-12-07: Docker 29.10.1, Compose v5.8.1. 설치 20초. 서버를 다시 켜도 Docker가 저절로 켜진다(`enabled`).

**4) 코드 받기와 비밀 정보 파일(.env)**

```bash
# 코드 받기(공개 레포라 로그인이 필요 없다)
git clone https://github.com/gundoan/what-to-eat.git
cd what-to-eat

# .env 만들기: 나만 읽을 수 있게 만들고, DB 비밀번호 두 개를 서버에서 무작위로 만들어 바로 넣는다
umask 077
cp .env.example .env
sed -i "s|^DB_PASSWORD=.*|DB_PASSWORD=$(openssl rand -base64 24)|" .env
sed -i "s|^DB_ROOT_PASSWORD=.*|DB_ROOT_PASSWORD=$(openssl rand -base64 24)|" .env
ls -l .env   # -rw------- 이면 된다
```

- 비밀번호는 화면에 한 번도 나오지 않고 서버의 `.env`에만 있다. 채팅, 문서, 깃 어디에도 적지 않는다. 로컬 비밀번호를 그대로 쓰지 않는다.
- 나중에 DB에 직접 들어갈 일이 있으면 서버에서 `.env`를 보고 쓴다.
- `SITE_ADDRESS`는 도메인을 정하기 전까지 비워 둔다(localhost로 뜬다).
- `DB_HOST`, `DB_PORT`, `COOKIE_SECURE`는 배포에서 쓰지 않는다(`compose.prod.yaml`이 정한다).
- `RATE_LIMIT_ENABLED`는 적지 않는다. 적지 않으면 요청 수 제한이 켜진다([84번](decisions.md#84-요청-수-제한)). 부하 테스트할 때만 `false`로 적고, 끝나면 지운다([loadtest/README.md](../loadtest/README.md#운영-서버에-부하를-줄-때-지킬-것)).

**5) 도메인 전에 서버 안에서 띄워 보기**: 도메인 없이도 이미지가 서버에서 만들어지고 뜨는지 먼저 확인한다.

```bash
docker compose -f compose.prod.yaml up -d --build
docker compose -f compose.prod.yaml ps                 # app, caddy, mysql이 running
curl -sk https://localhost/actuator/health            # {"status":"UP"}
```

- `SITE_ADDRESS`가 비어 있으면 Caddy는 localhost 주소로만 답한다. 밖에서 IP로 들어오면 http는 https로 넘겨지고, https는 IP용 인증서가 없어서 연결되지 않는다. 그래서 도메인을 연결하기 전에는 밖에서 아무것도 보이지 않는다. 도메인 전에 밖에서 보려면 7번의 임시 주소를 쓴다.
- 2026-12-07 결과(t4g.small):

| 항목 | 결과 |
|---|---|
| 첫 이미지 빌드 + 띄우기 | 123초 |
| 빌드하는 동안 서버 메모리 | 최대 1,208MB 사용. 스왑은 거의 안 씀(1MB) |
| 앱 시작 | 12.6초(빈 DB에 테이블 변경 8개 적용 포함) |
| 띄운 뒤 컨테이너 메모리 | 앱 314MB, MySQL 275MB, Caddy 12MB |
| 띄운 뒤 서버 전체 | 993MB 사용, 841MB 남음 |
| 디스크 | 29GB 중 8.5GB 사용(이미지 2.0GB, 빌드 캐시 1.9GB) |
| 확인 | 상태 `UP`, 첫 화면 200, 방 링크에 화면, http → https(308) |

**6) CPU 크레딧을 "표준"으로**([결정 66번](decisions.md#66-서버를-만들-때-정한-설정)): CPU를 많이 쓰는 처음 설치와 첫 빌드가 끝났으니, 크레딧이 바닥나도 돈이 더 나가지 않게 바꾼다.
- AWS 콘솔: EC2 → 인스턴스 → `what-to-eat` 선택 → "작업" → "인스턴스 설정" → "크레딧 사양 변경" → 무제한을 끄고 저장
- 다음에 다시 빌드할 때(8번)는 쌓아 둔 크레딧을 쓴다. 첫 빌드가 2분쯤이라, 시간당 쌓이는 크레딧(24)으로 충분하다.
- 2026-12-08에 바꿨다. 서버를 끄지 않아도 바로 바뀌었다.

**7) 로그를 서버의 시스템 로그(journald)에 남기기**([결정 90번](decisions.md#90-로그-남기기-컨테이너-로그를-서버의-journald에-4주-동안)): Docker는 컨테이너를 지울 때 그 로그도 지운다. 배포할 때마다 앱 컨테이너를 새로 만들어서, 그대로 두면 배포 전 로그가 사라진다. journald에 남기면 컨테이너를 다시 만들어도, 서버를 다시 켜도 4주 동안 남는다. 새 서버라면 5) 전에 해 두면 컨테이너를 한 번 덜 만든다.

```bash
cd ~/what-to-eat
# 보관 기간 4주, 최대 1GB(설정 파일의 설명 참고). journald만 다시 켜고, 사이트는 멈추지 않는다
sudo mkdir -p /etc/systemd/journald.conf.d
sudo cp deploy/journald.conf /etc/systemd/journald.conf.d/what-to-eat.conf
sudo systemctl restart systemd-journald
journalctl -u systemd-journald -n 3 --no-pager    # "max 1.0G"가 보이면 새 설정을 읽은 것이다

# 컨테이너 로그를 journald로 보낸다. .env.example에서 만든 .env라면 주석을 풀고, 그 전에 만든 .env라면 줄을 더한다
sed -i 's|^# LOG_DRIVER=journald|LOG_DRIVER=journald|' .env
grep -q '^LOG_DRIVER=journald' .env || printf '\nLOG_DRIVER=journald\n' >> .env
grep '^LOG_DRIVER=' .env                          # 이 줄만 본다(비밀번호 줄은 화면에 띄우지 않는다)
# 로그 설정이 바뀌어서 컨테이너 3개를 모두 새로 만든다. 그동안 응답하지 못한다(2026-12-30에 약 56초)
docker compose -f compose.prod.yaml up -d
docker inspect -f '{{.Name}} {{.HostConfig.LogConfig.Type}}' $(docker compose -f compose.prod.yaml ps -q)   # 셋 다 journald
```

- 로그 방식은 컨테이너를 만들 때 정해진다. 그래서 `.env`만 바꾸고 컨테이너를 새로 만들지 않으면 그대로 옛 방식(local이나 json-file)이다.
- MySQL도 새로 만들어지지만 데이터는 볼륨(`mysql-data`)에, 인증서는 볼륨(`caddy-data`)에 있어서 그대로다.
- 새 서버에서 5) 전에 할 때는 마지막 두 줄(`up -d`, `docker inspect`)을 건너뛴다. 5)에서 띄운 뒤 `docker inspect` 줄로 셋 다 journald인지 본다.
- 이미 돌고 있는 서버에 할 때(2026-12-30에 운영 서버에 한 것)
  - 진행 중인 방이 없을 때 한다.
  - 지금 컨테이너의 로그는 새로 만들 때 지워진다. 남기려면 그 전에 `docker logs --timestamps <컨테이너 이름> 2>&1 | systemd-cat -t <붙일 이름>`으로 journald에 옮긴다.
  - `up -d`가 MySQL부터 새로 만드는 동안 예전 앱이 DB 없이 남아 30초 동안 꺼지지 못해서, 예상(30~45초)보다 긴 약 56초 동안 응답하지 못했다([결정 90번](decisions.md#90-로그-남기기-컨테이너-로그를-서버의-journald에-4주-동안)의 결과). 다음에는 `up -d` 전에 `docker compose -f compose.prod.yaml stop`으로 먼저 꺼 본다(아직 해 보지 않았다).
- 지난 로그를 보는 명령은 9번에 있다.

## 7. 도메인 연결과 띄우기

2026-12-29에 이 순서대로 했다. 도메인은 Cloudflare에서 산 votewhattoeat.com이다. 이름과 연결 방법을 고른 이유는 [결정 87번](decisions.md#87-도메인-연결-votewhattoeatcom-cloudflare는-dns만)에 있다.

1. 도메인을 산 곳의 DNS 설정에서 A 기록 하나를 만든다. 이름은 `@`(도메인 그 자체), 값은 탄력적 IP, TTL은 Auto다.
   - Cloudflare에서는 **프록시를 끄고 "DNS only"(회색 구름)로 둔다.** 프록시를 켜면 손님 요청이 Cloudflare를 거쳐 와서, 서버가 보는 손님 IP가 모두 Cloudflare의 IP 몇 개가 된다. 그러면 IP별 요청 수 제한([결정 84번](decisions.md#84-요청-수-제한))이 여러 사람을 한 사람처럼 세서 같이 막는다. 인증서도 Caddy 대신 Cloudflare의 것이 손님에게 보여서, 이 문서와 흐름이 달라진다.
   - www와 IPv6(AAAA) 기록은 만들지 않았다. IP가 드러난다는 경고가 떠도 괜찮다. 원래 공개된 서버 주소다.
   - **기록을 넣기 전에는 그 이름을 조회하지 않는다.** 없는 기록을 조회하면 "없다"는 답이 DNS 서버(1.1.1.1 등)에 저장되어, 넣은 뒤에도 한동안 없다고 나온다. 저장 시간은 그 도메인 SOA 기록의 마지막 값이다(Cloudflare는 1800초).
   - 넣은 뒤 내 컴퓨터에서 `nslookup votewhattoeat.com 1.1.1.1`과 `nslookup votewhattoeat.com 8.8.8.8`로 확인한다. 두 곳 모두 탄력적 IP가 나와야 한다. 2026-12-29에는 넣자마자 나왔다.
2. 서버 `.env`의 `SITE_ADDRESS`를 도메인으로 바꾸고 Caddy만 다시 만든다.

   ```bash
   cd ~/what-to-eat
   cp -p .env .env.bak-$(date +%Y%m%d)     # 되돌릴 때 쓴다. 비밀번호가 들어 있으니 확인이 끝나면 지운다
   sed -i 's|^SITE_ADDRESS=.*|SITE_ADDRESS=votewhattoeat.com|' .env
   grep '^SITE_ADDRESS=' .env              # 이 줄만 본다(비밀번호 줄은 화면에 띄우지 않는다)
   docker compose -f compose.prod.yaml up -d --no-deps caddy
   docker compose -f compose.prod.yaml logs -f caddy   # "certificate obtained successfully"가 나오면 HTTPS 준비 끝(Ctrl+C로 나가기)
   ```
   - `SITE_ADDRESS`는 Caddy만 쓴다. `--no-deps caddy`는 Caddy만 다시 만들고 앱과 MySQL은 건드리지 않는다. `--build`를 붙이면 앱 이미지까지 다시 빌드하고, 그사이 코드가 바뀌었으면 앱도 새로 바뀐다.
   - 2026-12-29에는 Caddy가 뜨고 약 8초 만에 Let's Encrypt 인증서를 받았다(http-01 방식). 앱과 MySQL은 그대로였다.
   - 되돌리려면 백업 파일을 `.env`로 다시 복사하고 같은 `up -d --no-deps caddy`를 한다.
3. 내 컴퓨터에서 확인한다. `curl -s https://votewhattoeat.com/actuator/health`에 `"status":"UP"`이 보이고, `curl -sI http://votewhattoeat.com`이 308(https로 넘김)이다. 그다음 [직접 테스트 체크리스트](manual-test.md)의 "배포한 뒤 확인"을 하고, 확인에 쓴 방을 지운다(9번의 확인용 방 지우기).

**도메인 관리** (Cloudflare)
- 자동 갱신을 켜 두었다. 만료일(2027-12-29)보다 최대 30일 먼저 결제될 수 있다. 낸 등록비는 환불되지 않는다.
- 등록자 이메일을 확인하지 않으면 ICANN 규칙에 따라 도메인이 멈춘다. 네임서버가 주차 페이지로 바뀌고, 확인하면 자동으로 돌아온다. 확인을 요청하는 메일이 오면 링크를 누른다. Cloudflare의 Manage Domains → 도메인 → Contacts에서 확인할 것이 있는지 본다.
- 사이트가 갑자기 열리지 않으면 등록 정보에 정지 표시가 있는지 본다. `curl -s https://rdap.verisign.com/com/v1/domain/votewhattoeat.com`의 `status`에 `client hold`가 있으면 멈춘 것이다.

### 도메인을 사기 전: 임시 주소로 띄우기

2026-12-09부터 12-29까지 이 방법으로 띄웠다. 지금은 위의 도메인을 쓴다.

도메인이 없어도 sslip.io를 쓰면 진짜 인증서로 HTTPS를 띄울 수 있다. `203-0-113-5.sslip.io`처럼 IP의 점을 하이픈으로 바꾼 이름이 그 IP(203.0.113.5)를 가리킨다. 가입은 필요 없다. 고른 이유와 다른 방법은 [결정 67번](decisions.md#67-도메인을-사기-전에-임시-주소sslipio로-https-띄우기)에 있다.

```bash
cd ~/what-to-eat
sed -i 's|^SITE_ADDRESS=.*|SITE_ADDRESS=<탄력적-IP를-하이픈으로>.sslip.io|' .env
grep '^SITE_ADDRESS=' .env
docker compose -f compose.prod.yaml up -d            # 설정이 바뀐 caddy만 다시 만든다
docker compose -f compose.prod.yaml logs -f caddy    # "certificate obtained successfully"
```

- 내 컴퓨터에서 확인한다: `curl -s https://<임시-주소>/actuator/health`가 `{"status":"UP"}`이고, `curl -sI http://<임시-주소>`가 308(https로 넘김)이다.
- 남이 운영하는 서비스라 임시로만 쓴다. 도메인을 사면 위 2번처럼 `SITE_ADDRESS`를 도메인으로 바꾼다. 그러면 임시 주소로 만든 방 링크는 더 이상 열리지 않는다.

## 8. 새 코드로 바꾸기(다시 배포)

```bash
cd what-to-eat
git pull
docker compose -f compose.prod.yaml up -d --build
```

- 바뀐 서비스만 다시 만든다. 앱이 다시 뜨는 동안(운영 서버에서 약 11초. DB 구조를 바꾸는 배포는 Flyway가 도는 만큼 더 걸려서, 2026-12-28에는 약 14.5초 동안 응답하지 못했다) 열려 있던 화면에는 "연결이 끊겨서 다시 연결하는 중이에요..."가 보였다가 스스로 다시 연결된다.
- 옛 앱은 종료 신호를 받으면 열려 있는 방 화면(SSE) 연결을 먼저 닫고 바로 꺼진다(운영 서버에서 0.25초). 원인과 고친 방법은 [81번](decisions.md#81-서버를-끌-때-방-화면sse-연결부터-닫기)에 있다.
  - 전에는 이 연결이 끝나기를 30초까지 기다리다가 Docker에 강제로 꺼져서, 그만큼 더 끊겼다. 운영 서버에서 앱을 멈춘 8번 중 2번(2026-12-10, 2026-12-21)이 그랬고, 12-21에는 MySQL까지 다시 만들어서 약 60초 동안 응답하지 못했다.
- **`deploy/Caddyfile`이 바뀐 배포는 Caddy를 따로 새로 만든다.** 위 명령은 Caddy를 다시 만들지 않는다(compose 설정이 그대로라서). 게다가 Caddyfile은 파일 하나만 컨테이너에 이어 붙여(bind mount) 두었는데, `git pull`은 파일을 새 파일로 바꿔 써서 컨테이너는 옛 파일을 계속 본다. 그래서 Caddy 안에서 설정을 다시 읽게 해도(`caddy reload`) 옛 설정을 읽는다. 2026-12-28에 운영 서버의 Caddy가 한 버전 전 Caddyfile을 보고 있는 것을 확인했다([85번](decisions.md#85-caddy가-요청-본문을-받아-둔-뒤-앱에-넘기기-84번에서-찾은-스레드-붙잡기)).

  ```bash
  docker compose -f compose.prod.yaml up -d --force-recreate --no-deps caddy
  # 두 값이 같으면 Caddy가 새 설정을 보고 있다
  docker compose -f compose.prod.yaml exec caddy sha256sum /etc/caddy/Caddyfile; sha256sum deploy/Caddyfile
  ```

  새로 만드는 동안 HTTPS가 끊긴다. 방 화면이 열려 있으면 옛 Caddy가 그 연결이 끝나기를 기다리다가 10초 뒤 Docker에 강제로 꺼져서, 2026-12-28 운영 서버에서는 10.95초 동안 응답하지 못했다([85번](decisions.md#85-caddy가-요청-본문을-받아-둔-뒤-앱에-넘기기-84번에서-찾은-스레드-붙잡기)). 열려 있던 방 화면은 끊긴 뒤 스스로 다시 연결한다. 인증서는 볼륨(`caddy-data`)에 있어서 다시 받지 않는다.
- 배포로 끊기는 시간(위의 10~15초)은 UptimeRobot이 멈춘 것을 다시 확인하는 시간(약 47초)보다 짧아서, 배포 때문에 멈춤 알림([10번](#10-서버가-멈추면-알림-받기))이 올 일은 거의 없다. 더 오래 끊기는 배포(예: 2026-12-21의 약 60초)에서는 멈춤 알림이 올 수 있고, 5분쯤 뒤 다시 됨 알림이 따라온다. 배포 때문이면 따로 할 일은 없다.
- 배포해도 로그는 남는다. 컨테이너 로그는 서버의 journald에 4주 동안 남아서(6번의 7)), 새로 만들기 전 앱의 로그도 9번의 `journalctl`로 본다.
- 나중에는 main에 머지하면 자동으로 배포되게 바꾼다(CI/CD).

## 9. 자주 쓰는 명령

```bash
docker compose -f compose.prod.yaml ps              # 상태
docker compose -f compose.prod.yaml logs -f app     # 앱 로그(Ctrl+C로 나가기)
docker compose -f compose.prod.yaml logs app | grep "오래된 방"   # 매일 새벽 4시(한국 시간)의 방 정리 기록(지운 방 수)
docker compose -f compose.prod.yaml logs app | grep "\[gc\]" | tail   # 최근 GC 기록(멈춘 시간이 줄 끝에 ms로 나온다)
docker compose -f compose.prod.yaml logs app | grep "요청 수 제한"   # 1분마다 남는 거절 기록(몇 곳에서 몇 건. IP는 남기지 않는다)
docker inspect -f '{{.Name}} 다시 켜진 횟수={{.RestartCount}}' $(docker compose -f compose.prod.yaml ps -q)
sudo dmesg | grep -i "out of memory"                # 메모리 한도를 넘어 커널이 끈 기록
docker compose -f compose.prod.yaml restart app     # 앱만 다시 켜기
docker stats --no-stream                            # 컨테이너별 메모리와 CPU
free -h                                             # 서버 전체 메모리와 스왑
df -h                                               # 디스크
docker system prune                                 # 안 쓰는 이미지와 빌드 캐시 지우기(디스크가 찰 때)
```

**지난 로그 보기**: 위의 `logs`는 지금 컨테이너의 로그만 보여 준다. 배포나 다시 만들기 전의 로그까지 보려면 서버의 journald에서 본다(6번의 7)). 4주 동안 남는다.

```bash
TZ=Asia/Seoul journalctl CONTAINER_NAME=what-to-eat-prod-app-1 --since "2026-12-30 09:00" -o cat --no-pager   # 앱 로그(한국 시간 9시부터)
journalctl CONTAINER_NAME=what-to-eat-prod-app-1 --since "7 days ago" -o cat --no-pager | grep "오래된 방"    # 지난 7일의 방 정리 기록
TZ=Asia/Seoul journalctl -k --since "1 day ago" --no-pager | grep -i "out of memory"   # 커널이 메모리 한도를 넘은 컨테이너를 끈 기록
journalctl --disk-usage                                # 로그가 차지하는 용량(최대 1GB)
```

- Caddy는 `what-to-eat-prod-caddy-1`, MySQL은 `what-to-eat-prod-mysql-1`로 바꿔 쓴다. 새로 만들어도 컨테이너 이름이 같아서, 그 전 컨테이너의 로그가 이어서 나온다.
- `TZ=Asia/Seoul`을 앞에 붙이면 `--since`에 적은 시각과 화면의 시각이 한국 시간이다. 서버는 UTC로 돈다.
- `-o cat`은 로그 내용만 보여 준다. 앱 로그 줄에는 한국 시간이 적혀 있다.
- 같은 로그가 `/var/log/syslog`에도 복사된다. 그쪽도 약 4주 남는다.

**사용 통계 보기**: 지운 방의 숫자 요약과 아직 있는 방을 합쳐서 본다([86번](decisions.md#86-사용-통계-방을-지우기-전에-숫자-요약만-남기기)). 읽기만 한다.

```bash
docker compose -f compose.prod.yaml exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot --table "$MYSQL_DATABASE"' < deploy/usage-stats.sql
```

- 전체, 날짜별(최근 30일), 어떻게 끝났나, 참여 인원별, 기능을 쓴 방, 시간대, 많이 고른 단계 시간이 표 7개로 나온다. 칸의 뜻은 `deploy/usage-stats.sql`의 설명에 있고, 날짜와 시간은 한국 시간이다.
- 방이 하나도 없으면(지운 방의 요약도 없으면) 전체와 기능을 쓴 방, 표 2개만 나오고 숫자 칸은 0이나 NULL이다. 나머지 5개는 방을 묶어서 세는 표라 셀 방이 없으면 나오지 않는다. 날짜별은 최근 30일에 만든 방이 없을 때도 나오지 않는다. 2026-12-28 배포 직후의 운영 서버가 그랬다.
- DB 비밀번호는 작은따옴표 안에 있어서 서버의 셸이 아니라 MySQL 컨테이너 안에서 풀린다. 화면이나 명령 기록에 남지 않는다.

**확인용 방 지우기**: 배포를 확인하려고 만든 방([배포한 뒤 확인](manual-test.md#배포한-뒤-확인-컴퓨터--휴대폰-1대-이상))은 확인이 끝나면 지운다. 그대로 두면 7일 뒤 방 정리가 실제로 쓴 방처럼 사용 통계에 남긴다. 먼저 방 주소 끝의 코드(`/rooms/` 뒤의 10글자)로 방 번호를 찾는다. `ABCDE12345` 자리에 코드를 넣는다. 읽기만 한다.

```bash
docker compose -f compose.prod.yaml exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot --table "$MYSQL_DATABASE"' <<'SQL'
SELECT id, status, created_at, (SELECT COUNT(*) FROM participant p WHERE p.room_id = r.id) AS people
FROM room r WHERE code = 'ABCDE12345';
SQL
```

만든 시각(UTC)과 인원을 보고 확인에 쓴 방이 맞으면, 그 번호를 `@id`에 넣어 지운다. 방이 여러 개면 번호마다 한 번씩 돌린다.

```bash
docker compose -f compose.prod.yaml exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot --table "$MYSQL_DATABASE"' <<'SQL'
SET @id = 0;
START TRANSACTION;
SELECT id, status, created_at FROM room WHERE id = @id FOR UPDATE;
UPDATE room SET result_menu_id = NULL WHERE id = @id;
UPDATE menu SET merged_into_id = NULL WHERE room_id = @id;
DELETE FROM vote WHERE ballot_id IN (SELECT id FROM ballot WHERE room_id = @id);
DELETE FROM ballot WHERE room_id = @id;
DELETE FROM merge_group_member WHERE merge_group_id IN (SELECT id FROM merge_group WHERE room_id = @id);
DELETE FROM merge_group WHERE room_id = @id;
DELETE FROM pick_turn WHERE room_id = @id;
DELETE FROM menu WHERE room_id = @id;
DELETE FROM participant WHERE room_id = @id;
DELETE FROM room WHERE id = @id;
SELECT ROW_COUNT() AS rooms_deleted;
COMMIT;
SQL
```

- 앱의 방 정리, [부하 테스트 방 지우기](load-test.md#테스트로-생긴-방-지우기)와 같은 순서로 한 트랜잭션 안에서 지운다. 사용 통계에 요약은 남기지 않는다.
- 코드는 대소문자를 구분한다. 그래서 코드는 변수에 담지 않고 조회에 글자 그대로 쓴다. 변수(`SET @code = ...`)에 담아 비교하면, 컨테이너 안의 mysql이 접속할 때 쓰는 정렬(`latin1_swedish_ci`, 대소문자를 구분하지 않음)로 비교돼서 대소문자만 다른 코드도 찾는다(내 PC에서 확인, [86번](decisions.md#86-사용-통계-방을-지우기-전에-숫자-요약만-남기기)의 배운 것).
- `@id`를 0 그대로 두거나 없는 번호를 넣으면 아무것도 지우지 않는다(`rooms_deleted`가 0).
- 방이나 방의 행(참여자, 메뉴 등)을 가리키는 테이블이 새로 생기면 이 SQL도 고친다. 고치지 않으면 지우는 도중 외래 키 오류가 난다. 그러면 mysql이 거기서 멈추고, 트랜잭션이 끝나지 않은 채 접속이 끊겨서 그때까지 지운 것이 모두 되돌려진다.

## 10. 서버가 멈추면 알림 받기

UptimeRobot(무료)이 서버 밖에서 5분마다 상태 확인 주소를 불러 보고, 멈추면 메일을 보낸다. 2026-12-29에 사용자가 가입하고 설정했다. 고른 이유와 다른 방법, 앱을 일부러 멈춰서 잰 결과는 [89번](decisions.md#89-서버가-멈추면-알림-받기-uptimerobot-무료로-밖에서-확인)에 있다.

- **확인하는 주소**: `https://votewhattoeat.com/actuator/health`. 손님과 같은 길(도메인 → Caddy → 앱 → DB)로 들어와서, 200(`UP`)이 아니면 멈춘 것으로 본다.
  - 앱이 꺼졌으면 Caddy가 502를 준다. DB가 멈췄으면 앱이 30초 동안 DB를 기다리다가 503(`DOWN`)을 준다. 서버나 Caddy가 멈췄으면 응답이 없다.
- **보는 곳**: UptimeRobot 대시보드(https://dashboard.uptimerobot.com)에 사용자 계정으로 로그인한다. 감시는 하나다. 멈췄던 기록은 3개월 동안 남는다.
- **알림**: 정기 확인에서 멈춘 것을 찾으면, 다른 곳에서 약 15초 간격으로 3번 더 확인하고(약 47초) 메일을 보낸다. 다시 응답하면 다음 정기 확인(약 5분 뒤)에서 다시 됨 메일을 보낸다. 제목에 `Monitor is DOWN`, `Monitor is UP`이 들어간다.
  - 멈추고 메일이 오기까지 1~6분 걸린다. 2026-12-30에 앱을 멈춰 보니 약 4분 걸렸다.
  - 메일에 적힌 멈춘 시간은 확인한 시각으로만 센 것이라 실제와 다르다(짧게 멈춰도 5분 넘게 적힌다). 실제 시간은 앱 로그로 본다.
  - 무료는 알림을 한 번만 보내고 다시 보내지 않는다. 2026-12-29 시험에서는 멈춤 메일이 한 통 빠졌다.

### 알림이 오면

1. 휴대폰이나 PC에서 상태 확인 주소를 연다.
   - `"status":"UP"`이 보이면 이미 다시 된 것이다. 2번에서 무슨 일이 있었는지만 본다.
   - 502면 앱이 꺼져 있다. 30초쯤 돌다가 503이면 DB 문제다. 아예 열리지 않으면 서버, Caddy, 도메인 중 하나다.
2. 서버에 접속해서([5번](#5-내-컴퓨터에서-서버에-접속하기ssh)) 본다.

   ```bash
   cd ~/what-to-eat
   docker compose -f compose.prod.yaml ps                    # 모두 running인지. STATUS의 시간이 짧으면 최근에 다시 켜진 것이다
   docker compose -f compose.prod.yaml logs --tail 100 app   # 앱의 마지막 로그
   journalctl CONTAINER_NAME=what-to-eat-prod-app-1 --since "1 hour ago" -o cat --no-pager | tail -n 100   # 그사이 앱을 새로 만들었어도 그 전 로그까지(9번)
   free -h                                                   # 서버 메모리
   ```

3. 아래 [문제가 생기면](#문제가-생기면) 표에서 증상을 찾는다.

- 서버에 접속도 안 되면 AWS 콘솔에서 서버(EC2)가 켜져 있는지와 상태 검사를 본다.
- 다시 됨 메일이 오기 전까지는 아직 멈춰 있는 것이다.

### 무료에서 안 되는 것

- **인증서 만료**: 인증서가 만료돼도 "Up"으로 본다. Caddy가 만료되기 전에 알아서 갱신하지만(지금 인증서는 90일짜리이고 30일쯤 남았을 때 갱신한다), 가끔 만료일을 직접 본다. 내 PC의 Git Bash에서:

  ```bash
  echo | openssl s_client -connect votewhattoeat.com:443 -servername votewhattoeat.com 2>/dev/null | openssl x509 -noout -enddate
  ```

  `notAfter=` 뒤가 만료일(UTC)이다. 2주도 안 남았으면 갱신이 실패하고 있는 것이니, 서버에서 `docker compose -f compose.prod.yaml logs caddy`의 오류를 본다.
- **도메인 만료**: 알려 주지 않는다. Cloudflare에서 자동 갱신을 켜 두었다([87번](decisions.md#87-도메인-연결-votewhattoeatcom-cloudflare는-dns만)).
- **알림 반복**: 한 통이 빠지면 다시 오지 않는다. 휴대폰에 UptimeRobot 앱을 깔면 같은 알림을 앱으로도 받을 수 있다(무료).

## 문제가 생기면

| 증상 | 확인할 것 |
|---|---|
| 멈춤 알림 메일이 왔다 | 10번의 [알림이 오면](#알림이-오면) 순서대로 본다 |
| HTTPS가 안 된다(인증서를 못 받음) | 도메인이 탄력적 IP를 가리키는지(`nslookup 도메인`), 보안 그룹에 80과 443이 열려 있는지, `logs caddy`의 오류 |
| 앱이 계속 다시 켜진다 | `logs app`. 앱과 Caddy는 스왑을 쓰지 못하게 해 두어서, 메모리 한도를 넘으면 커널이 끄고 다시 켜진다([80번](decisions.md#80-메모리-한도-다시-나누기-79번에서-찾은-502-고치기)). `sudo dmesg \| grep -i "out of memory"`, `docker stats`, `free -h`로 확인 |
| 링크를 열면 빈 화면 | 브라우저 개발자 도구의 네트워크 탭에서 404가 난 파일 확인. 새로 배포한 직후라면 새로고침 |
| 접속이 안 된다 | 서버가 켜져 있는지(AWS 콘솔), `docker compose ps`가 모두 running인지 |
| "요청이 너무 많습니다"가 뜬다 | 요청 수 제한에 걸렸다(429). `logs app \| grep "요청 수 제한"`으로 몇 곳에서 몇 건을 거절했는지 본다. 한 회사처럼 많은 사람이 IP 하나를 같이 쓰는 곳에서 걸리면, `application.yml`의 `app.rate-limit` 한도를 올려 다시 배포한다([84번](decisions.md#84-요청-수-제한)) |
| SSH 접속이 안 된다 | 5번의 "안 될 때" 표 |

## 처음 배포 기록

| 날짜 | 한 것 | 결과 |
|---|---|---|
| 2026-11-29 | 2번 리허설 | 이상 없음([결정 62~64번](decisions.md#62-배포-구성-서버-한-대에-이미지-하나와-caddy)) |
| 2026-11-29~30 | 3번 AWS 가입, 크레딧 활동 | 무료 플랜, 지역은 시드니로 정해짐. 활동은 예산, Lambda, DynamoDB, Bedrock, EC2 연습 서버를 했다. EC2 활동이 "완료"로 바뀌었는지는 아직 확인하지 않았다 |
| 2026-11-30 | 4번 서버 만들기 | t4g.small, Ubuntu 24.04 Arm, 탄력적 IP 연결, 상태 검사 3/3 통과. 내 컴퓨터에서 SSH 포트(22)가 열리는 것을 확인했다 |
| 2026-12-07 | 5번 접속, 6번 서버 준비, 도메인 없이 서버 안에서 띄우기 | 서버 명령은 Claude가 실행했다. 업데이트와 다시 켜기, 스왑 2GB, Docker 29.10.1, `.env`(비밀번호는 서버에서 만듦), 첫 빌드 123초. 앱, MySQL, Caddy가 모두 떴다 |
| 2026-12-08 | 6번의 6) CPU 크레딧을 표준으로 | 사용자가 AWS 콘솔에서 바꿨다. 서버를 끄지 않아도 바로 바뀌었다 |
| 2026-12-09 | 7번을 임시 주소로: 도메인 없이 HTTPS로 띄우고 휴대폰으로 확인 | 도메인(votemenu.com)은 해외 결제 카드가 생긴 뒤에 사기로 해서, 임시 주소(sslip.io)로 띄웠다([결정 67번](decisions.md#67-도메인을-사기-전에-임시-주소sslipio로-https-띄우기)). 인증서를 바로 받았다. 컴퓨터 크롬과 안드로이드 휴대폰으로 "배포한 뒤 확인"을 모두 통과했다 |
| 2026-12-29 | 7번을 도메인으로: votewhattoeat.com 사기, A 기록, 주소 바꾸기, 휴대폰으로 확인 | votemenu.com은 카드를 기다리는 사이 다른 사람이 먼저 사서, 이름을 다시 골랐다. 사용자가 Cloudflare에서 사고 A 기록을 넣었다(프록시 끔). Caddy만 다시 만들었고, 약 8초 만에 인증서를 받았다. 컴퓨터 크롬과 안드로이드 휴대폰으로 "배포한 뒤 확인"을 통과했고, 확인에 쓴 방은 지웠다([결정 87번](decisions.md#87-도메인-연결-votewhattoeatcom-cloudflare는-dns만)) |
| 2026-12-29~30 | 10번 서버가 멈추면 알림 받기: UptimeRobot 가입, 앱을 멈춰서 재기 | 사용자가 무료로 가입하고 감시를 만들었다. 운영 서버의 앱을 두 번 멈춰 봤다. 두 번 다 멈춘 것을 찾았고, 멈춤 메일은 두 번째에만 왔다(멈추고 약 4분 뒤). 다시 됨 메일은 두 번 다 왔다([결정 89번](decisions.md#89-서버가-멈추면-알림-받기-uptimerobot-무료로-밖에서-확인)) |
| 2026-12-30 | 6번의 7) 로그를 journald에 남기기(운영 중인 서버에) | 진행 중인 방이 없을 때 했다. 세 컨테이너를 새로 만들 때 약 56초, 확인하려고 앱만 다시 만들 때 약 14초 응답하지 못했다. 앱을 다시 만든 뒤에도 그 전 앱의 로그가 남아 있었다([결정 90번](decisions.md#90-로그-남기기-컨테이너-로그를-서버의-journald에-4주-동안)) |
| **다음** | 아이폰으로 확인 | |

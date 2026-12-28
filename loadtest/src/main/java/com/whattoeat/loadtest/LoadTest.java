package com.whattoeat.loadtest;

/**
 * 부하 테스트 프로그램의 시작점. 옵션을 읽고 시나리오 하나를 돌린다. 쓰는 방법은 loadtest/README.md에 있다.
 *
 * <p>
 * 끝날 때 종료 코드로 결과를 알린다: 통과 기준을 모두 지켰으면 0, 기준을 넘은 단계가 있으면 1, 옵션이 잘못됐으면 2.
 * </p>
 */
public final class LoadTest {

	private LoadTest() {
	}

	public static void main(String[] args) throws Exception {
		Options options;
		try {
			options = Options.parse(args);
		}
		catch (IllegalArgumentException e) {
			System.err.println(e.getMessage());
			System.err.println("예: java -jar loadtest.jar --target https://localhost --insecure --scenario one-game");
			System.exit(2);
			return;
		}

		Metrics metrics = new Metrics();
		metrics.startCpuSampler();
		Report report = new Report(options);
		System.out.printf("시나리오 %s · 방 인원 %d명 · 생각하는 시간 %d~%dms%n",
				options.scenario().name().toLowerCase().replace('_', '-'), options.roomSize(),
				options.thinkMin().toMillis(), options.thinkMax().toMillis());
		if (options.fakeIps()) {
			System.out.println("방마다 다른 IP인 것처럼 보낸다(--fake-ips). 앞단이 X-Forwarded-For를 믿게 바꾼 실험에서만 효과가 있다.");
		}
		boolean passed;
		try (Api api = new Api(options, metrics)) {
			passed = switch (options.scenario()) {
				case ONE_GAME -> new OneGameScenario(api, options, report).run();
				case RAMP -> new RampScenario(api, options, report).run();
				case IDLE -> new IdleScenario(api, options, report).run();
			};
		}
		report.done();
		// HTTP 클라이언트가 남긴 스레드를 기다리지 않고 바로 끝낸다.
		System.exit(passed ? 0 : 1);
	}

}

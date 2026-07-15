.PHONY: build app

build:
	cd app/src/main/zig && zig build -Doptimize=ReleaseSmall jni

app:
	./gradlew assembleDebug
	./gradlew installDebug
	adb shell am start -n com.itsvks.saaya/.MainActivity

fmt:
	ktfmt --kotlinlang-style $(shell find $(KT_SRC) -name '*.kt')

lint:
	ktlint "app/src/**/*.kt" "app/**/*.gradle.kts"


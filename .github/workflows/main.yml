name: AshirCar
on: [push, workflow_dispatch]
jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - run: unzip -o AshirCar.zip -d newapp
      - run: cp MainActivity.java newapp/app/src/main/java/com/ashir/car/
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: 17
      - uses: gradle/actions/setup-gradle@v4
        with:
          gradle-version: '8.7'
      - run: |
          gradle -p newapp assembleDebug > log.txt 2>&1 && exit 0
          cat log.txt
          grep -E -A2 "error:|went wrong" log.txt | head -n 9 | while IFS= read -r line; do echo "::error::$line"; done
          exit 1
      - uses: actions/upload-artifact@v4
        with:
          name: AshirCar-APK
          path: newapp/app/build/outputs/apk/debug/*.apk

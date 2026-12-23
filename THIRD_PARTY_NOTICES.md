# Third party notices

## liudao-timer

`app/src/main/java/app/local/narutosubstitutiontimer/engine/RoundClock.kt` is a Kotlin port of `RoundReader.java` from liudao-timer (https://github.com/boyi408/liudao-timer), including its 28x18 bitmap of the digits "60". It is used under this licence:

```
MIT License

Copyright (c) 2026 Liudao Timer contributors

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

None of liudao-timer's pictures are included here. Its MIT licence does not cover them.

## Libraries and build tools

These are downloaded by Gradle and are not part of the source, except for the wrapper.

| Part | Used for | Licence |
| --- | --- | --- |
| Kotlin standard library | inside the APK | Apache License 2.0 |
| Gradle wrapper (`gradlew`, `gradlew.bat`, `gradle/wrapper/`) | building, included in this repository | Apache License 2.0 |
| Android Gradle Plugin | building | Apache License 2.0 |
| AndroidX Test Runner, UI Automator | tests only | Apache License 2.0 |
| JUnit 4 | tests only | Eclipse Public License 1.0 |

The Apache License 2.0 is at https://www.apache.org/licenses/LICENSE-2.0

## App icon

`app/src/main/res/drawable-nodpi/ic_launcher_foreground.png` was generated with ChatGPT for this project. It is not taken from the game. The file still carries its original content credentials.

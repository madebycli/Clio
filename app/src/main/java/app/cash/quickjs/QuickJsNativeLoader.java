/*
 * Copyright (C) 2021 Square, Inc.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package app.cash.quickjs;

// Clio: the native library of this runtime ships as libcashqjs.so (soname patched to match), because the QuickJS
// runtime Clio itself uses ships a libquickjs.so too. Extensions that use app.cash.quickjs (provided by Mihon) need
// this one. The classes are unchanged from app.cash.quickjs:quickjs-android 0.9.2; the native library is the build
// Mihon ships (com.github.zhanghai.quickjs-java:quickjs-android:547f5b1597, 0.9.3 with BigInt, 16 KB pages), which
// site scripts that extensions run rely on.
final class QuickJsNativeLoader {
  static void load() {
    System.loadLibrary("cashqjs");
  }
}

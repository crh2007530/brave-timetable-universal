# 第三方开源组件与参考说明

本项目为个人学习与校园自用作品，课表、日程等基础框架基于上游 **拾光课程表（ShiguangSchedule）**（Apache-2.0，Copyright 2025 XingHeYuZhuan）开发，校园生活与教务相关功能由本项目独立实现。

以下列明所使用或参考的开源项目与对应许可协议：

## 1. 拾光课程表（Apache-2.0）

- 项目：ShiguangSchedule（拾光课程表）
- 作者：XingHeYuZhuan
- 仓库：<https://github.com/ShiGuangSchedule/shiguangschedule>
- 协议：Apache License 2.0（完整许可文本见根目录 `LICENSE`）

## 2. 拾光教务适配仓库（MIT）

- 项目：shiguang_warehouse
- 仓库：<https://github.com/ShiGuangSchedule/shiguang_warehouse>
- 协议：MIT License

## 3. SchedR（MIT）—— 快递身份码唤起协议参考

- 项目：SchedR · 校园助手
- 作者：Alansmaolt
- 仓库：<https://github.com/Alansmaolt/SchedR>
- 协议：MIT License
- 说明：快递取件身份码唤起深链格式参考其 `data/pickup/IdentityCode.kt`，完整 MIT 许可文本见下文。

## 4. 校园与教务官方接口

通用教务系统（正方、树维、强智等）页面的交互均依据官方公开网页结构独立实现，属于接口互操作事实。

## 5. 其他开源依赖

本项目使用的第三方开源依赖库清单及协议说明见根目录 `THIRD_PARTY_NOTICES.md`。

---

## MIT License（SchedR）

```
MIT License

Copyright (c) 2026 Alansmaolt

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

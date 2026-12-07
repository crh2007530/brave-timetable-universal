package com.xingheyuzhuan.shiguangschedule.ui.exams

/**
 * 通用网页考试信息提取脚本：
 *   1. 支持标准 <table> 与同源 iframe
 *   2. 自动合并 ElementUI / AntDesign / Layui / EasyUI / jqGrid 拆分为双 <table> 的表头与表体
 *   3. 支持现代纯 div 的 ARIA role="table" / role="grid" 表格
 *   4. 若页面为卡片/列表布局（无表格），自动按考试日期时间特征做兜底提取
 */
internal const val EXAM_PAGE_SCRIPT = """
(function () {
    const exams = [];
    const seen = new Set();
    const compact = text => (text || "").replace(/[\s*＊:：()（）]/g, "");
    const cellText = cell => (cell.innerText || cell.textContent || "").trim();
    const courseColRe = /^(课程名称|课程名|考试科目|考试课程|考试名称|科目名称|考核科目|科目|课程)$/;
    const examSignalRe = /(考试|考场|座位|座号|考核|教室|地点|日期|时间)/;
    const dateColRe = /^(考试日期|考试安排日期|考核日期|日期)$/;
    const timeColRe = /^(考试时间|考试时间段|考试安排|考试时段|考试时间安排|考试起止时间|考核时间|考试日期时间|时间)$/;
    const roomColRe = /^(考试地点|考试教室|考试场地|考场地点|考场名称|考场号|考场|教室名称|教室|地点|场地)$/;

    function pushExam(course, date, time, room, seat) {
        const c = (course || "").trim();
        if (!c || /^(暂无|没有|合计|总计|共\d|序号)/.test(c)) return;
        const d = (date || "").trim();
        const t = (time || "").trim();
        const r = (room || "").trim();
        const s = (seat || "").trim();
        if (!d && !t && !r && !s) return;
        const key = [c, d, t, r, s].join("|");
        if (seen.has(key)) return;
        seen.add(key);
        exams.push({ course: c, date: d, time: t, room: r, seat: s, details: [] });
    }

    function parseMatrix(rows) {
        let headings = null;
        for (const values of rows) {
            if (!values || !values.length) continue;
            const labels = values.map(compact);
            const courseColumn = labels.findIndex(label => courseColRe.test(label));
            if (courseColumn >= 0 && labels.some(label => examSignalRe.test(label))) {
                headings = labels;
                continue;
            }
            if (!headings) continue;
            const value = pattern => {
                const index = headings.findIndex(label => pattern.test(label));
                return index < 0 ? "" : (values[index] || "");
            };
            pushExam(
                value(courseColRe),
                value(dateColRe),
                value(timeColRe),
                value(roomColRe),
                value(/座/)
            );
        }
    }

    function tableToRows(table) {
        const out = [];
        for (const row of table.rows) {
            if (!row.getClientRects().length) continue;
            out.push(Array.from(row.cells, cellText));
        }
        return out;
    }

    function ariaToRows(el) {
        const out = [];
        for (const row of el.querySelectorAll('[role="row"]')) {
            if (!row.getClientRects().length) continue;
            const cells = Array.from(row.querySelectorAll('[role="columnheader"],[role="rowheader"],[role="gridcell"],[role="cell"]'));
            if (cells.length) out.push(cells.map(cellText));
        }
        return out;
    }

    function scanCards(doc) {
        const dateTimeRe = /(20\d{2}[-/.年]\d{1,2}[-/.月]\d{1,2}日?)|(\d{1,2}:\d{2}\s*[-~～至]\s*\d{1,2}:\d{2})/;
        const candidates = doc.querySelectorAll('li, [class*="card"], [class*="item"], [class*="exam"], [class*="row"]');
        for (const el of candidates) {
            if (!el.getClientRects().length) continue;
            if (el.querySelector('table')) continue;
            const raw = (el.innerText || "").trim();
            if (raw.length < 10 || raw.length > 400) continue;
            if (!dateTimeRe.test(raw)) continue;
            const lines = raw.split(/\n+/).map(s => s.trim()).filter(Boolean);
            if (lines.length < 2) continue;
            const course = lines[0].replace(/^(课程名称|考试科目|科目|课程)[:：]?\s*/, "").trim();
            let date = "", time = "", room = "", seat = "";
            for (const line of lines.slice(1)) {
                if (!date) {
                    const dm = line.match(/20\d{2}[-/.年]\d{1,2}[-/.月]\d{1,2}日?/);
                    if (dm) date = dm[0];
                }
                if (!time) {
                    const tm = line.match(/\d{1,2}:\d{2}\s*[-~～至]\s*\d{1,2}:\d{2}/);
                    if (tm) time = tm[0];
                }
                if (!room && /(考场|教室|地点|场地|楼|室)/.test(line)) {
                    room = line.replace(/^(考试地点|考场|教室|地点|场地)[:：]?\s*/, "").trim();
                }
                if (!seat && /座/.test(line)) {
                    seat = line.replace(/^(座位号|座号|座位)[:：]?\s*/, "").trim();
                }
            }
            if (course && (date || time)) pushExam(course, date, time, room, seat);
        }
    }

    function readPage(page, depth) {
        if (depth > 4) return;
        let doc;
        try { doc = page.document; } catch (_) { return; }
        const matrices = [];
        for (const table of doc.querySelectorAll("table")) {
            if (!table.getClientRects().length) continue;
            const rows = tableToRows(table);
            if (rows.length) matrices.push(rows);
        }
        // 合并拆表头与表体的相邻表格（ElementUI / AntDesign / EasyUI / jqGrid）
        for (let i = 0; i < matrices.length; i++) {
            const cur = matrices[i];
            const next = matrices[i + 1];
            if (next && cur.length <= 2 && next.length >= 1) {
                const c0 = cur[0]?.length || 0;
                const n0 = next[0]?.length || 0;
                if (c0 >= 2 && Math.abs(c0 - n0) <= 2) {
                    parseMatrix(cur.concat(next));
                }
            }
            parseMatrix(cur);
        }
        for (const aria of doc.querySelectorAll('[role="table"],[role="grid"]')) {
            if (!aria.getClientRects().length || aria.tagName === "TABLE") continue;
            parseMatrix(ariaToRows(aria));
        }
        if (exams.length === 0) {
            scanCards(doc);
        }
        for (const frame of doc.querySelectorAll("iframe,frame")) {
            try { if (frame.contentWindow) readPage(frame.contentWindow, depth + 1); } catch (_) {}
        }
    }
    readPage(window, 0);
    return JSON.stringify(exams);
})()
"""

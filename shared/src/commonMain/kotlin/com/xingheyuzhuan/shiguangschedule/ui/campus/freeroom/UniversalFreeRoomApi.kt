package com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom

/**
 * 通用多教务空教室查询脚本集。
 *
 * 支持三大主流教务原生接口 + 任意教务通用表格嗅探：
 *   1. 新正方教务 (/jwglxt) —— 江西中医药大学等全国绝大多数高校
 *   2. 树维教务 (/eams)
 *   3. 强智教务 (/jsxsd)   —— 全国第二大教务系统
 *   4. 万能表格提取        —— 任意网页模式一键提取教室卡片
 *
 * 所有楼栋、校区、教室类型均在登录后动态从本校教务页拉取，绝不写死某校 ID。
 */
internal object UniversalFreeRoomApi {

    /** 供下拉框使用的通用选项（楼栋 / 校区 / 类型）。 */
    data class OptionItem(val id: String, val name: String)

    /** 节次预设：同时提供正方位掩码与起止节次（1-based）。 */
    data class SectionPreset(
        val id: String,
        val label: String,
        val startNode: Int,
        val endNode: Int,
    ) {
        /** 正方 jcd 位掩码：第 k 节 = 1 << (k - 1)。 */
        val zfBitmask: Int
            get() {
                var mask = 0
                for (n in startNode..endNode) mask = mask or (1 shl (n - 1))
                return mask
            }
    }

    val SECTION_PRESETS: List<SectionPreset> = listOf(
        SectionPreset("all", "全天", 1, 10),
        SectionPreset("1-2", "1–2节", 1, 2),
        SectionPreset("3-4", "3–4节", 3, 4),
        SectionPreset("5-6", "5–6节", 5, 6),
        SectionPreset("7-8", "7–8节", 7, 8),
        SectionPreset("9-10", "9–10节", 9, 10),
    )

    private fun jsEsc(s: String): String =
        s.replace("\\", "\\\\")
            .replace("'", "\\'")
            .replace("\n", "")
            .replace("\r", "")

    /**
     * 登录后自动探测当前学校教务的楼栋 / 校区 / 类型 / 学年学期。
     * 通过 BraveBridge.post(JSON) 回传 { tag: 'meta', ... }。
     */
    fun discoverScript(engine: AcademicEngine): String = when (engine) {
        AcademicEngine.ZFSOFT -> zfDiscoverScript()
        AcademicEngine.EAMS -> eamsDiscoverScript()
        AcademicEngine.QZ -> qzDiscoverScript()
        else -> webExtractTableScript()
    }

    /**
     * 新正方 (/jwglxt) 元数据探测：
     * 自动获取 xnm(学年)、xqm(学期)、gnmkdm、校区(xqh_id)、教学楼(lh)、类别(cdlb_id)、周次。
     */
    fun zfDiscoverScript(): String = """
(async function() {
  function post(p) { try { BraveBridge.post(JSON.stringify(p)); } catch (e) {} }
  function readSelect(doc, selectors) {
    for (var i = 0; i < selectors.length; i++) {
      var el = doc.querySelector(selectors[i]);
      if (!el) continue;
      var opts = Array.prototype.slice.call(el.querySelectorAll('option')).map(function(o) {
        return { id: (o.value || '').trim(), name: (o.textContent || '').replace(/\s+/g, ' ').trim(), selected: o.selected };
      }).filter(function(o) { return o.id && o.name && o.name !== '全部' && o.name !== '--请选择--' && o.name !== '请选择'; });
      if (opts.length) return { el: el, opts: opts };
    }
    return { el: null, opts: [] };
  }
  try {
    var baseMatch = location.pathname.match(/^(.*\/jwglxt)(?:\/|$)/i);
    var base = location.origin + (baseMatch ? baseMatch[1] : '/jwglxt');
    var gnmkdm = 'N2155';
    var pageHtml = '';
    var pageUrl = '';

    // 尝试从当前页及同源 iframe 菜单找精确的空教室路径与 gnmkdm
    function scanMenuLinks(doc, depth) {
      if (depth > 3) return;
      var links = Array.prototype.slice.call(doc.querySelectorAll('a[onclick],a[href]'));
      for (var i = 0; i < links.length; i++) {
        var raw = (links[i].getAttribute('onclick') || '') + ' ' + (links[i].getAttribute('href') || '');
        if (raw.indexOf('cdjy_cxKxcdlb') >= 0) {
          var m = raw.match(/gnmkdm=([A-Za-z0-9]+)/i) || raw.match(/'(N\d+)'/i);
          if (m && m[1]) { gnmkdm = m[1]; return; }
        }
      }
      var frames = doc.querySelectorAll('iframe,frame');
      for (var f = 0; f < frames.length; f++) {
        try { if (frames[f].contentDocument) scanMenuLinks(frames[f].contentDocument, depth + 1); } catch (fe) {}
      }
    }
    scanMenuLinks(document, 0);

    var candidates = [
      base + '/cdjy/cdjy_cxKxcdlb.html?gnmkdm=' + encodeURIComponent(gnmkdm) + '&layout=default',
      base + '/cdjy/cdjy_cxKxcdlb.html?gnmkdm=N2155',
      base + '/cdjy/cdjy_cxKxcdlb.html'
    ];
    for (var c = 0; c < candidates.length; c++) {
      var r = await fetch(candidates[c], { credentials: 'include' });
      var txt = await r.text();
      if (txt && (txt.indexOf('xqh_id') >= 0 || txt.indexOf('cdjy') >= 0 || txt.indexOf('lh') >= 0)) {
        pageHtml = txt;
        pageUrl = candidates[c];
        break;
      }
    }
    if (!pageHtml) {
      post({ tag: 'meta_fallback', engine: 'zfsoft', message: '未自动定位到新正方空教室页，可直接切网页模式使用' });
      return;
    }

    var doc = new DOMParser().parseFromString(pageHtml, 'text/html');
    var xnmSel = readSelect(doc, ['#xnm', 'select[name="xnm"]']);
    var xqmSel = readSelect(doc, ['#xqm', 'select[name="xqm"]']);
    var xqhSel = readSelect(doc, ['#xqh_id', 'select[name="xqh_id"]']);
    var lhSel  = readSelect(doc, ['#lh', 'select[name="lh"]']);
    var lbSel  = readSelect(doc, ['#cdlb_id', 'select[name="cdlb_id"]']);

    var xnm = (xnmSel.el && xnmSel.el.value) || (xnmSel.opts.find(function(o){return o.selected;}) || xnmSel.opts[0] || {}).id || '';
    var xqm = (xqmSel.el && xqmSel.el.value) || (xqmSel.opts.find(function(o){return o.selected;}) || xqmSel.opts[0] || {}).id || '';

    // 尝试探测当前教学周
    var curWeek = 1;
    var checkedZcd = doc.querySelector('input[name="zcd"]:checked');
    if (checkedZcd && checkedZcd.value) {
      var v = parseInt(checkedZcd.value, 10);
      if (v > 0) {
        if ((v & (v - 1)) === 0 && v > 25) {
          curWeek = Math.round(Math.log(v) / Math.LN2) + 1;
        } else if (v <= 25) {
          curWeek = v;
        }
      }
    }

    post({
      tag: 'meta',
      engine: 'zfsoft',
      xnm: xnm,
      xqm: xqm,
      gnmkdm: gnmkdm,
      currentWeek: curWeek,
      pageUrl: pageUrl,
      campuses: xqhSel.opts.map(function(o){ return { id: o.id, name: o.name }; }),
      buildings: lhSel.opts.map(function(o){ return { id: o.id, name: o.name }; }),
      types: lbSel.opts.map(function(o){ return { id: o.id, name: o.name }; })
    });
  } catch (e) {
    post({ tag: 'meta_fallback', engine: 'zfsoft', message: '探测教务配置失败：' + String(e) });
  }
})();
""".trimIndent()

    /**
     * 新正方 (/jwglxt) 空教室查询。
     * @param xnm 学年，如 "2026"
     * @param xqm 学期，如 "3" / "12"
     * @param week 教学周（1..25）
     * @param dayOfWeek 星期几（1=周一 .. 7=周日）
     * @param jcdMask 节次位掩码（如 1-2节=3, 全天=1023）
     */
    fun zfQueryScript(
        xnm: String,
        xqm: String,
        gnmkdm: String,
        week: Int,
        dayOfWeek: Int,
        jcdMask: Int,
        campusId: String = "",
        buildingId: String = "",
        typeId: String = "",
    ): String {
        val safeWeek = week.coerceIn(1, 25)
        val zcdMask = 1 shl (safeWeek - 1)
        val safeDow = dayOfWeek.coerceIn(1, 7)
        val safeGnmkdm = gnmkdm.ifBlank { "N2155" }
        return """
(async function() {
  function post(p) { try { BraveBridge.post(JSON.stringify(p)); } catch (e) {} }
  try {
    var baseMatch = location.pathname.match(/^(.*\/jwglxt)(?:\/|$)/i);
    var base = location.origin + (baseMatch ? baseMatch[1] : '/jwglxt');
    var url = base + '/cdjy/cdjy_cxKxcdlb.html?doType=query&gnmkdm=' + encodeURIComponent('${jsEsc(safeGnmkdm)}');
    var params = new URLSearchParams();
    params.set('fwzt', 'cx');
    params.set('xqh_id', '${jsEsc(campusId)}');
    params.set('xnm', '${jsEsc(xnm)}');
    params.set('xqm', '${jsEsc(xqm)}');
    params.set('cdlb_id', '${jsEsc(typeId)}');
    params.set('cdejlb_id', '');
    params.set('qszws', '');
    params.set('jszws', '');
    params.set('cdmc', '');
    params.set('lh', '${jsEsc(buildingId)}');
    params.set('jyfs', '0');
    params.set('cdjylx', '');
    params.set('sfffjj', '');
    params.set('zcd', '$zcdMask');
    params.set('xqj', '$safeDow');
    params.set('jcd', '$jcdMask');
    params.set('_search', 'false');
    params.set('nd', String(Date.now()));
    params.set('queryModel.showCount', '100');
    params.set('queryModel.currentPage', '1');
    params.set('queryModel.sortName', 'cdbh');
    params.set('queryModel.sortOrder', 'asc');
    params.set('time', '1');

    var res = await fetch(url, {
      method: 'POST',
      credentials: 'include',
      headers: {
        'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8',
        'X-Requested-With': 'XMLHttpRequest'
      },
      body: params.toString()
    });
    var text = await res.text();

    // 优先解析标准新正方 JSON
    try {
      var data = JSON.parse(text);
      var items = data.items || data.rows || [];
      if (Array.isArray(items)) {
        var rows = items.map(function(it, idx) {
          var name = it.cdmc || it.cdbh || it.jsmc || '';
          var building = it.jxlmc || it.lh || it.jxl || '';
          var campus = it.xqmc || it.xqh_id || '';
          var device = it.cdlbmc || it.cdlb || it.bz || '';
          var cap = String(it.zws || it.kszws1 || it.rnrs || '');
          return [String(idx + 1), String(name), String(building), String(campus), String(device), cap];
        }).filter(function(r) { return r[1].trim().length > 0; });
        post({ tag: 'table', engine: 'zfsoft', rows: rows, total: data.totalResult || rows.length });
        return;
      }
    } catch (jsonErr) {}

    // 若学校魔改返回 HTML，尝试提示切换网页或登录失效
    if (text.indexOf('login') >= 0 || text.indexOf('统一身份认证') >= 0) {
      post({ tag: 'error', message: '登录状态已过期，请点击右上角「教务页面」重新登录' });
    } else {
      post({ tag: 'error', message: '该校新正方接口格式有定制，请点右上角「网页模式」直接查看' });
    }
  } catch (e) {
    post({ tag: 'error', message: '查询异常：' + String(e) });
  }
})();
""".trimIndent()
    }

    /** 树维 (/eams) 元数据探测：动态读取该校全部教学楼与教室类型。 */
    fun eamsDiscoverScript(): String = """
(async function() {
  function post(p) { try { BraveBridge.post(JSON.stringify(p)); } catch (e) {} }
  function readSelect(doc, sel) {
    var el = doc.querySelector(sel);
    if (!el) return [];
    return Array.prototype.slice.call(el.querySelectorAll('option')).map(function(o) {
      return { id: (o.value || '').trim(), name: (o.textContent || '').replace(/\s+/g, ' ').trim() };
    }).filter(function(o) { return o.id && o.name && o.name !== '...' && o.name !== '全部'; });
  }
  try {
    var baseMatch = location.pathname.match(/^(.*\/eams)(?:\/|$)/i);
    var base = location.origin + (baseMatch ? baseMatch[1] : '/eams');
    await fetch(base + '/homeExt!main.action', { credentials: 'include' });
    var res = await fetch(base + '/classroom/apply/free.action', { credentials: 'include' });
    var html = await res.text();
    var doc = new DOMParser().parseFromString(html, 'text/html');
    post({
      tag: 'meta',
      engine: 'eams',
      campuses: readSelect(doc, 'select[name="classroom.campus.id"]'),
      buildings: readSelect(doc, 'select[name="classroom.building.id"]'),
      types: readSelect(doc, 'select[name="classroom.type.id"]')
    });
  } catch (e) {
    post({ tag: 'meta_fallback', engine: 'eams', message: String(e) });
  }
})();
""".trimIndent()

    /** 树维 (/eams) 空教室查询。 */
    fun eamsQueryScript(
        date: String,
        campusId: String = "",
        buildingId: String = "",
        typeId: String = "",
    ): String = """
(async function() {
  function post(p) { try { BraveBridge.post(JSON.stringify(p)); } catch (e) {} }
  try {
    var baseMatch = location.pathname.match(/^(.*\/eams)(?:\/|$)/i);
    var base = location.origin + (baseMatch ? baseMatch[1] : '/eams');
    await fetch(base + '/homeExt!main.action', { credentials: 'include' });
    var body = [
      'seats=', 'classroom.name=',
      'classroom.type.id=' + encodeURIComponent('${jsEsc(typeId)}'),
      'classroom.campus.id=' + encodeURIComponent('${jsEsc(campusId)}'),
      'classroom.building.id=' + encodeURIComponent('${jsEsc(buildingId)}'),
      'cycleTime.cycleCount=1',
      'cycleTime.dateBegin=' + encodeURIComponent('${jsEsc(date)}'),
      'cycleTime.dateEnd=' + encodeURIComponent('${jsEsc(date)}'),
      'cycleTime.cycleType=1',
      'roomApplyTimeType=1',
      'timeBegin=' + encodeURIComponent('00:00'),
      'timeEnd=' + encodeURIComponent('00:00')
    ].join('&');
    var res = await fetch(base + '/classroom/apply/free!search.action', {
      method: 'POST',
      credentials: 'include',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8' },
      body: body
    });
    var html = await res.text();
    var doc = new DOMParser().parseFromString(html, 'text/html');
    var tables = Array.prototype.slice.call(doc.querySelectorAll('table'));
    if (!tables.length) {
      post({ tag: 'error', message: '接口没返回表格（可能登录过期）' });
      return;
    }
    var trs = Array.prototype.slice.call(tables[0].querySelectorAll('tr'));
    function cells(tr) {
      return Array.prototype.map.call(tr.querySelectorAll('td,th'), function(c) {
        return (c.innerText || c.textContent || '').replace(/\s+/g, ' ').trim();
      });
    }
    var rows = trs.slice(1).map(cells).filter(function(r) {
      return r.some(function(c) { return c.length > 0; });
    });
    post({ tag: 'table', engine: 'eams', rows: rows, date: '${jsEsc(date)}' });
  } catch (e) {
    post({ tag: 'error', message: String(e) });
  }
})();
""".trimIndent()

    /** 强智 (/jsxsd) 元数据探测：拉取空教室表单楼栋与校区。 */
    fun qzDiscoverScript(): String = """
(async function() {
  function post(p) { try { BraveBridge.post(JSON.stringify(p)); } catch (e) {} }
  function readSelect(doc, sel) {
    var el = doc.querySelector(sel);
    if (!el) return [];
    return Array.prototype.slice.call(el.querySelectorAll('option')).map(function(o) {
      return { id: (o.value || '').trim(), name: (o.textContent || '').replace(/\s+/g, ' ').trim() };
    }).filter(function(o) { return o.id && o.name && o.name.indexOf('请选择') < 0; });
  }
  try {
    var baseMatch = location.pathname.match(/^(.*\/jsxsd)(?:\/|$)/i);
    var base = location.origin + (baseMatch ? baseMatch[1] : '/jsxsd');
    var res = await fetch(base + '/kbxx/kxjs_query', { credentials: 'include' });
    var html = await res.text();
    var doc = new DOMParser().parseFromString(html, 'text/html');
    post({
      tag: 'meta',
      engine: 'qz',
      campuses: readSelect(doc, '#xqbh, select[name="xqbh"]'),
      buildings: readSelect(doc, '#jxlbh, select[name="jxlbh"]'),
      types: readSelect(doc, '#jslx, select[name="jslx"]')
    });
  } catch (e) {
    post({ tag: 'meta_fallback', engine: 'qz', message: String(e) });
  }
})();
""".trimIndent()

    /** 强智 (/jsxsd) 空教室查询。 */
    fun qzQueryScript(
        week: Int,
        dayOfWeek: Int,
        startNode: Int,
        endNode: Int,
        campusId: String = "",
        buildingId: String = "",
    ): String = """
(async function() {
  function post(p) { try { BraveBridge.post(JSON.stringify(p)); } catch (e) {} }
  try {
    var baseMatch = location.pathname.match(/^(.*\/jsxsd)(?:\/|$)/i);
    var base = location.origin + (baseMatch ? baseMatch[1] : '/jsxsd');
    var params = new URLSearchParams();
    params.set('typewhere', 'jszq');
    params.set('xqbh', '${jsEsc(campusId)}');
    params.set('jxlbh', '${jsEsc(buildingId)}');
    params.set('zc1', '$week');
    params.set('zc2', '$week');
    params.set('xqs', '$dayOfWeek');
    params.set('xqe', '$dayOfWeek');
    params.set('jc1', '${startNode.toString().padStart(2, '0')}');
    params.set('jc2', '${endNode.toString().padStart(2, '0')}');
    var res = await fetch(base + '/kbxx/jsjy_query2', {
      method: 'POST',
      credentials: 'include',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8' },
      body: params.toString()
    });
    var html = await res.text();
    var doc = new DOMParser().parseFromString(html, 'text/html');
    var tables = Array.prototype.slice.call(doc.querySelectorAll('table'));
    if (!tables.length) {
      post({ tag: 'error', message: '强智接口未返回表格，可切到「网页模式」直接查看' });
      return;
    }
    var best = tables.reduce(function(a, b) {
      return b.querySelectorAll('tr').length > a.querySelectorAll('tr').length ? b : a;
    }, tables[0]);
    var trs = Array.prototype.slice.call(best.querySelectorAll('tr'));
    var rows = [];
    for (var i = 1; i < trs.length; i++) {
      var tds = Array.prototype.map.call(trs[i].querySelectorAll('td'), function(td) {
        return (td.innerText || td.textContent || '').replace(/\s+/g, ' ').trim();
      }).filter(Boolean);
      if (tds.length >= 1) {
        rows.push([String(rows.length + 1), tds[0], tds[1] || '', tds[2] || '', tds[3] || '', tds[4] || '']);
      }
    }
    post({ tag: 'table', engine: 'qz', rows: rows });
  } catch (e) {
    post({ tag: 'error', message: '强智查询失败：' + String(e) });
  }
})();
""".trimIndent()

    /**
     * 万能表格嗅探：在任意教务网页结果页点「提取本页教室」，
     * 支持同源 iframe、ElementUI/AntDesign/EasyUI 双表头合并、ARIA 表格，并按表头自动对齐列。
     */
    fun webExtractTableScript(): String = """
(function() {
  function post(p) { try { BraveBridge.post(JSON.stringify(p)); } catch (e) {} }
  function cellTxt(el) { return (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim(); }
  function tableToMatrix(t) {
    var trs = Array.prototype.slice.call(t.querySelectorAll('tr'));
    return trs.map(function(tr) {
      return Array.prototype.map.call(tr.querySelectorAll('th,td'), cellTxt);
    }).filter(function(r) { return r.some(function(c){ return c.length > 0; }); });
  }
  function ariaToMatrix(el) {
    var rows = Array.prototype.slice.call(el.querySelectorAll('[role="row"]'));
    return rows.map(function(row) {
      return Array.prototype.map.call(
        row.querySelectorAll('[role="columnheader"],[role="rowheader"],[role="gridcell"],[role="cell"]'),
        cellTxt
      );
    }).filter(function(r) { return r.some(function(c){ return c.length > 0; }); });
  }
  function collectMatrices(doc, out, depth) {
    if (depth > 4) return;
    try {
      var ts = doc.querySelectorAll('table');
      var local = [];
      for (var i = 0; i < ts.length; i++) {
        var m = tableToMatrix(ts[i]);
        if (m.length) local.push(m);
      }
      for (var k = 0; k < local.length; k++) {
        var cur = local[k], next = local[k + 1];
        if (next && cur.length <= 2 && next.length >= 1 && Math.abs((cur[0]||[]).length - (next[0]||[]).length) <= 2) {
          out.push(cur.concat(next));
        }
        out.push(cur);
      }
      var arias = doc.querySelectorAll('[role="table"],[role="grid"]');
      for (var a = 0; a < arias.length; a++) {
        if (arias[a].tagName === 'TABLE') continue;
        var am = ariaToMatrix(arias[a]);
        if (am.length >= 2) out.push(am);
      }
      var frames = doc.querySelectorAll('iframe,frame');
      for (var j = 0; j < frames.length; j++) {
        try {
          if (frames[j].contentDocument) collectMatrices(frames[j].contentDocument, out, depth + 1);
        } catch (fe) {}
      }
    } catch (e) {}
  }
  try {
    var matrices = [];
    collectMatrices(document, matrices, 0);
    if (!matrices.length) {
      post({ tag: 'error', message: '当前网页里没找到教室表格，请先在网页里点一次查询' });
      return;
    }
    var best = matrices.reduce(function(a, b) { return b.length > a.length ? b : a; }, matrices[0]);
    var headers = (best[0] || []).map(function(h){ return h.replace(/\s+/g, ''); });
    function colOf(re) { return headers.findIndex(function(h){ return re.test(h); }); }
    var nameIdx = colOf(/^(教室|教室名称|场地|场地名称|教室编号|名称)$/);
    var bldIdx = colOf(/(教学楼|楼栋|所在楼|楼宇)/);
    var cmpIdx = colOf(/校区/);
    var typeIdx = colOf(/(类型|类别|用途|设备)/);
    var capIdx = colOf(/(座|容量|人数)/);

    var rows = [];
    for (var i = 1; i < best.length; i++) {
      var cells = best[i];
      if (cells.length >= 2 && cells.some(function(c){ return c.length > 0; })) {
        var name, building, campus, device, cap;
        if (nameIdx >= 0) {
          name = cells[nameIdx] || '';
          building = bldIdx >= 0 ? (cells[bldIdx] || '') : '';
          campus = cmpIdx >= 0 ? (cells[cmpIdx] || '') : '';
          device = typeIdx >= 0 ? (cells[typeIdx] || '') : '';
          cap = capIdx >= 0 ? (cells[capIdx] || '') : '';
        } else {
          var looksLikeIndex = /^\d+$/.test(cells[0]);
          name = looksLikeIndex ? (cells[1] || '') : cells[0];
          building = looksLikeIndex ? (cells[2] || '') : (cells[1] || '');
          campus = looksLikeIndex ? (cells[3] || '') : (cells[2] || '');
          device = looksLikeIndex ? (cells[4] || '') : (cells[3] || '');
          cap = looksLikeIndex ? (cells[5] || '') : (cells[4] || '');
        }
        if (name) rows.push([String(rows.length + 1), name, building, campus, device, cap]);
      }
    }
    if (!rows.length) {
      post({ tag: 'error', message: '表格里还没有数据行，请先在网页上查询一次' });
      return;
    }
    post({ tag: 'table', engine: 'web', rows: rows });
  } catch (e) {
    post({ tag: 'error', message: '提取失败：' + String(e) });
  }
})();
""".trimIndent()
}

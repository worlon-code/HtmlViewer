package com.worlon.htmlviewer.text

import com.worlon.htmlviewer.text.PreviewHtml.escape

/** Pages that show data: JSON as a tree that folds, and DBML as a diagram of tables. */
object DataViews {

    private const val MAX_VALUES = 20_000
    private const val MAX_TABLES = 200

    // region JSON

    fun json(text: String, look: PageLook): String {
        val value = try {
            Json.parse(text)
        } catch (e: JsonError) {
            val line = text.lineSequence().elementAtOrNull(e.line - 1).orEmpty()
            val from = (e.column - 60).coerceAtLeast(0)
            val shown = line.drop(from).take(120)
            return PreviewHtml.page(
                "<main><h3>This is not valid JSON</h3><p>Line ${e.line}, column ${e.column}: ${escape(e.message.orEmpty())}</p>" +
                    "<pre>${escape(shown)}\n${" ".repeat((e.column - 1 - from).coerceIn(0, 120))}^</pre>" +
                    "<p>The Code tab shows the whole text.</p></main>",
                look
            )
        }
        var left = MAX_VALUES
        var wasCut = false
        val out = StringBuilder()

        fun node(key: String?, path: String, child: JsonValue, depth: Int) {
            if (left-- <= 0) {
                wasCut = true
                return
            }
            val label = if (key == null) "" else "<b>${escape(key)}</b><i>: </i>"
            val entries: List<Triple<String, String, JsonValue>>? = when (child) {
                is JsonValue.Obj -> child.entries.map { (raw, v) ->
                    val name = Json.unquote(raw)
                    Triple(name, if (PLAIN.matches(name)) "$path.$name" else "$path[$raw]", v)
                }
                is JsonValue.Arr -> child.items.mapIndexed { i, v -> Triple("$i", "$path[$i]", v) }
                else -> null
            }
            if (entries != null) {
                val isList = child is JsonValue.Arr
                val count = if (isList) Amounts.of(entries.size, "item") else Amounts.of(entries.size, "key")
                out.append("<details class=\"node\"").append(if (depth < 3) " open" else "")
                out.append("><summary data-path=\"").append(escape(path)).append("\">").append(label)
                out.append("<span class=\"kind\">").append(if (isList) "[ ] " else "{ } ").append(count).append("</span></summary><div class=\"in\">")
                for ((name, where, v) in entries) {
                    if (left <= 0) {
                        wasCut = true
                        break
                    }
                    node(name, where, v, depth + 1)
                }
                out.append("</div></details>")
                return
            }
            val (kind, raw) = when (child) {
                is JsonValue.Str -> "s" to child.raw
                is JsonValue.Num -> "n" to child.raw
                else -> "w" to (child as JsonValue.Word).raw
            }
            out.append("<div class=\"leaf\" data-path=\"").append(escape(path)).append("\">").append(label)
            out.append("<span class=\"").append(kind).append("\">").append(escape(raw)).append("</span></div>")
        }

        node(null, "$", value, 0)

        val body = """
<div id="bar"><input id="find" type="search" placeholder="Search keys and values" autocomplete="off">
<button id="open">Open all</button><button id="shut">Close all</button></div>
${if (wasCut) "<p class=\"cut\">Showing the first $MAX_VALUES values. The Code tab has them all.</p>" else ""}
<div id="tree">$out</div><div id="tip" hidden></div>
<style>
#bar { position: sticky; top: 0; background: var(--page); display: flex; gap: 6px; padding: 8px 10px; border-bottom: 1px solid var(--line); }
#find { flex: 1; min-width: 0; font-size: 15px; padding: 8px 12px; border-radius: 20px; border: 1px solid var(--line); background: var(--panel); color: var(--text); }
button { font-size: 13px; border: 0; border-radius: 18px; padding: 0 12px; background: var(--panel); color: var(--link); }
#tree { padding: 10px 12px 60px; font: 13.5px/1.9 monospace; }
.in { margin-left: 8px; padding-left: 10px; border-left: 1px solid var(--line); }
.leaf { padding-left: 15px; overflow-wrap: anywhere; }
summary { cursor: pointer; }
b { font-weight: 600; } i { font-style: normal; color: var(--muted); }
.kind { color: var(--muted); }
.s { color: ${if (look == PageLook.LIGHT) "#1b6e3c" else "#8fd6a3"}; white-space: pre-wrap; }
.n { color: ${if (look == PageLook.LIGHT) "#8a4b00" else "#f0b37a"}; }
.w { color: var(--link); font-weight: 600; }
.hit { background: ${if (look == PageLook.LIGHT) "#ffe27a" else "#6b5700"}; }
.cut { padding: 0 12px; color: var(--muted); }
#tip { position: fixed; left: 12px; right: 12px; bottom: 12px; padding: 10px 14px; border-radius: 12px; background: var(--head); color: var(--on-head); font: 13px monospace; overflow-wrap: anywhere; }
</style>
<script>
(function () {
  var tree = document.getElementById('tree'), tip = document.getElementById('tip'), timer;
  function all(selector) { return Array.prototype.slice.call(tree.querySelectorAll(selector)); }
  document.getElementById('open').onclick = function () { all('details').forEach(function (d) { d.open = true; }); };
  document.getElementById('shut').onclick = function () { all('details').forEach(function (d, i) { d.open = i === 0; }); };
  function say(text) { tip.textContent = text; tip.hidden = false; clearTimeout(timer); timer = setTimeout(function () { tip.hidden = true; }, 4000); }
  function copy(text) {
    var box = document.createElement('textarea');
    box.value = text; box.setAttribute('readonly', ''); box.style.position = 'fixed'; box.style.opacity = '0';
    document.body.appendChild(box); box.select();
    var done = document.execCommand('copy'); box.remove(); return done;
  }
  // A tap on a value copies it. A long press on any row copies where it is.
  tree.addEventListener('click', function (event) {
    var leaf = event.target.closest('.leaf');
    if (!leaf) return;
    var value = leaf.querySelector('span').textContent;
    if (value.charAt(0) === '"') value = JSON.parse(value);
    say(copy(value) ? 'Copied the value of ' + leaf.dataset.path : 'This could not be copied.');
  });
  tree.addEventListener('contextmenu', function (event) {
    var row = event.target.closest('[data-path]');
    if (!row) return;
    event.preventDefault();
    say(copy(row.dataset.path) ? 'Copied ' + row.dataset.path : 'This could not be copied.');
  });
  document.getElementById('find').addEventListener('input', function () {
    var wanted = this.value.toLowerCase();
    all('.hit').forEach(function (e) { e.classList.remove('hit'); });
    if (!wanted) return;
    all('b, .leaf > span').forEach(function (e) {
      if (e.textContent.toLowerCase().indexOf(wanted) < 0) return;
      e.classList.add('hit');
      for (var p = e.parentNode; p !== tree; p = p.parentNode) if (p.tagName === 'DETAILS' && p !== e.parentNode.parentNode) p.open = true;
      var own = e.parentNode.tagName === 'SUMMARY' ? e.parentNode.parentNode.parentNode : null;
      for (; own && own !== tree; own = own.parentNode) if (own.tagName === 'DETAILS') own.open = true;
    });
    var first = tree.querySelector('.hit');
    if (first) first.scrollIntoView({ block: 'center' });
  });
})();
</script>"""
        return PreviewHtml.page(body, look)
    }

    private val PLAIN = Regex("[A-Za-z_][A-Za-z0-9_]*")

    // endregion

    // region DBML

    fun dbml(text: String, look: PageLook): String {
        val schema = Dbml.parse(text)
        if (schema.tables.isEmpty()) {
            return PreviewHtml.page("<main><p>No tables were found in this file. The Code tab shows its text.</p></main>", look)
        }
        val tables = schema.tables.take(MAX_TABLES)
        val cards = StringBuilder()
        tables.forEachIndexed { t, table ->
            cards.append("<div class=\"card\" data-t=\"$t\"><h2>").append(escape(table.name)).append("</h2>")
            table.columns.forEachIndexed { c, column ->
                val marks = listOfNotNull(
                    "PK".takeIf { column.isKey }, "FK".takeIf { column.isForeign },
                    "U".takeIf { column.isUnique && !column.isKey }
                ).joinToString(" ")
                cards.append("<div class=\"col").append(if (column.isKey) " key" else "").append("\" id=\"c${t}_$c\">")
                cards.append("<em>").append(marks).append("</em><span>").append(escape(column.name)).append("</span><u>")
                cards.append(escape(column.type)).append(if (column.isRequired && !column.isKey) " <s>NN</s>" else "").append("</u></div>")
            }
            cards.append("</div>")
        }
        for (enum in schema.enums.take(MAX_TABLES)) {
            cards.append("<div class=\"card enum\"><h2>enum ").append(escape(enum.name)).append("</h2>")
            for (value in enum.values) cards.append("<div class=\"col\"><em></em><span>").append(escape(value)).append("</span></div>")
            cards.append("</div>")
        }
        // Only numbers and fixed words go into the script.
        val links = schema.links.filter { it.fromTable < tables.size && it.toTable < tables.size }.joinToString(",", "[", "]") {
            "[${it.fromTable},${it.fromColumn},${it.toTable},${it.toColumn},${if (it.fromMany) 1 else 0},${if (it.toMany) 1 else 0}]"
        }
        val summary = Amounts.of(schema.tables.size, "table") + ", " + Amounts.of(schema.links.size, "link")
        val cut = if (schema.tables.size > MAX_TABLES) " Showing the first $MAX_TABLES tables." else ""

        val body = """
<p id="sum">$summary.$cut Pinch to zoom, tap a table to see its links.</p>
<script>var paneWidth = window.innerWidth;</script>
<div id="board"><svg id="lines"></svg>$cards</div>
<style>
#sum { margin: 0; padding: 8px 12px; font-size: 13px; color: var(--muted); }
#board { position: relative; }
#lines { position: absolute; left: 0; top: 0; overflow: visible; pointer-events: none; }
.card { position: absolute; width: max-content; min-width: 170px; max-width: 320px; background: var(--panel); border: 1px solid var(--line); border-radius: 12px; overflow: hidden; }
.card h2 { margin: 0; font-size: 14px; padding: 7px 12px; background: var(--head); color: var(--on-head); overflow-wrap: anywhere; }
.col { display: flex; gap: 8px; align-items: center; padding: 3px 12px 3px 8px; font: 12.5px/1.7 monospace; border-top: 1px solid var(--line); }
.col em { font-style: normal; font-size: 9.5px; font-weight: 700; color: var(--link); width: 30px; flex: none; }
.col span { flex: 1; overflow-wrap: anywhere; }
.col u { text-decoration: none; color: var(--muted); }
.col s { text-decoration: none; font-size: 9.5px; font-weight: 700; }
.col.key span { font-weight: 700; }
.enum h2 { background: var(--line); color: var(--text); }
.card.faded { opacity: .25; }
.card.picked { outline: 3px solid var(--link); }
path { fill: none; stroke: var(--muted); stroke-width: 1.5; }
text { fill: var(--muted); font: 700 13px sans-serif; }
g.faded { opacity: .1; }
g.lit path { stroke: var(--link); stroke-width: 2.5; }
g.lit text { fill: var(--link); }
</style>
<script>
(function () {
  var links = $links, board = document.getElementById('board'), svg = document.getElementById('lines');
  var cards = Array.prototype.slice.call(board.querySelectorAll('.card'));
  var tables = cards.filter(function (c) { return c.dataset.t !== undefined; });
  var near = tables.map(function () { return []; });
  links.forEach(function (l) { if (l[0] !== l[2]) { near[l[0]].push(l[2]); near[l[2]].push(l[0]); } });

  // Columns of cards: the best connected table first, what links to it in the next column, and so on.
  var columns = [], level = [], alone = [];
  var order = tables.map(function (c, i) { return i; }).sort(function (a, b) { return near[b].length - near[a].length; });
  order.forEach(function (start) {
    if (level[start] !== undefined) return;
    if (!near[start].length) { alone.push(cards.indexOf(tables[start])); return; }
    var queue = [start]; level[start] = 0;
    while (queue.length) {
      var t = queue.shift();
      (columns[level[t]] = columns[level[t]] || []).push(t);
      near[t].forEach(function (n) { if (level[n] === undefined) { level[n] = level[t] + 1; queue.push(n); } });
    }
  });
  cards.forEach(function (c, i) { if (c.dataset.t === undefined) alone.push(i); });

  var x = 30, height = 0, width = 0;
  columns.forEach(function (column) {
    var y = 12, wide = 0;
    column.forEach(function (t) {
      var card = tables[t];
      card.style.left = x + 'px'; card.style.top = y + 'px';
      y += card.offsetHeight + 26; wide = Math.max(wide, card.offsetWidth);
    });
    x += wide + 80; height = Math.max(height, y); width = x - 50;
  });
  // Tables without links, and enums, go below in rows.
  var left = 30, top = height + 12, row = 0, room = Math.max(width, paneWidth) - 10;
  alone.forEach(function (i) {
    var card = cards[i];
    if (left > 30 && left + card.offsetWidth > room) { left = 30; top += row + 20; row = 0; }
    card.style.left = left + 'px'; card.style.top = top + 'px';
    left += card.offsetWidth + 24; row = Math.max(row, card.offsetHeight); width = Math.max(width, left);
  });
  if (alone.length) height = top + row;
  board.style.width = width + 30 + 'px'; board.style.height = height + 40 + 'px';
  svg.setAttribute('width', width + 30); svg.setAttribute('height', height + 40);

  function element(name, attributes, parent) {
    var e = document.createElementNS('http://www.w3.org/2000/svg', name);
    for (var a in attributes) e.setAttribute(a, attributes[a]);
    parent.appendChild(e); return e;
  }
  function spot(t, c) {
    var card = tables[t], col = document.getElementById('c' + t + '_' + c);
    return { left: card.offsetLeft, right: card.offsetLeft + card.offsetWidth, y: card.offsetTop + col.offsetTop + col.offsetHeight / 2 };
  }
  var groups = links.map(function (l) {
    var a = spot(l[0], l[1]), b = spot(l[2], l[3]), group = element('g', {}, svg);
    // Each end leaves its card on the side that faces the other one.
    var ax, bx, ad, bd;
    if (a.right < b.left) { ax = a.right; ad = 1; bx = b.left; bd = -1; }
    else if (b.right < a.left) { ax = a.left; ad = -1; bx = b.right; bd = 1; }
    else { ax = a.left; ad = -1; bx = b.left; bd = -1; }
    var bend = Math.max(26, Math.abs(bx - ax) / 2);
    element('path', { d: 'M' + ax + ' ' + a.y + ' C' + (ax + ad * bend) + ' ' + a.y + ' ' + (bx + bd * bend) + ' ' + b.y + ' ' + bx + ' ' + b.y }, group);
    function mark(x, y, d, many) {
      element('text', { x: x + d * 5, y: y - 4, 'text-anchor': d > 0 ? 'start' : 'end' }, group).textContent = many ? '*' : '1';
    }
    mark(ax, a.y, ad, l[4]); mark(bx, b.y, bd, l[5]);
    return group;
  });

  // Starts with the whole diagram in view, unless that would make it too small to read. Pinching zooms from there.
  // The page's width was read before the diagram could widen it.
  if (board.offsetWidth > paneWidth) board.style.zoom = Math.max(0.4, paneWidth / board.offsetWidth).toFixed(3);

  var picked = null;
  board.addEventListener('click', function (event) {
    var card = event.target.closest('.card');
    var t = card && card.dataset.t !== undefined ? Number(card.dataset.t) : null;
    picked = t === picked ? null : t;
    tables.forEach(function (c, i) {
      c.classList.toggle('picked', i === picked);
      c.classList.toggle('faded', picked !== null && i !== picked && near[picked].indexOf(i) < 0);
    });
    groups.forEach(function (g, i) {
      var on = picked !== null && (links[i][0] === picked || links[i][2] === picked);
      g.classList.toggle('lit', on); g.classList.toggle('faded', picked !== null && !on);
    });
  });
})();
</script>"""
        return PreviewHtml.page(body, look)
    }

    // endregion
}

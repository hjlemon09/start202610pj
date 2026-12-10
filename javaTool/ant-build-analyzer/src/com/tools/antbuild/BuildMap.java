package com.tools.antbuild;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One self-contained HTML page (no external files, works offline) that shows the whole build as a map: start targets,
 * the call tree of any target in run order with the conditions on each call, who calls a definition and its
 * pseudo-code.
 */
final class BuildMap {
    private BuildMap() {
    }

    static String render(AntModel m, List<Path> roots) {
        List<AntModel.Def> all = new ArrayList<>(m.defs);
        for (AntFile f : m.files) {
            AntModel.Def top = m.topByFile.get(f);
            if (!top.calls.isEmpty()) all.add(top);
        }
        Map<AntModel.Def, Integer> ids = new IdentityHashMap<>();
        for (int i = 0; i < all.size(); i++) ids.put(all.get(i), i);
        Map<AntFile, Integer> fileIds = new IdentityHashMap<>();
        for (int i = 0; i < m.files.size(); i++) fileIds.put(m.files.get(i), i);

        Outline outline = new Outline(m, Set.of(), List.of());
        StringBuilder j = new StringBuilder(1 << 16);
        j.append("{\"roots\":[");
        for (int i = 0; i < roots.size(); i++) j.append(i == 0 ? "" : ",").append(q(roots.get(i).toString()));
        j.append("],\"files\":[");
        for (int i = 0; i < m.files.size(); i++) {
            AntFile f = m.files.get(i);
            j.append(i == 0 ? "" : ",").append("{\"rel\":").append(q(f.rel)).append(",\"path\":").append(q(f.path.toString()))
                    .append(",\"project\":").append(q(f.project())).append(",\"def\":").append(q(f.root.attr("default")))
                    .append('}');
        }
        j.append("],\"defs\":[");
        for (int i = 0; i < all.size(); i++) {
            AntModel.Def d = all.get(i);
            XmlNode n = d.node;
            boolean target = d.kind.equals("target") || d.kind.equals("extension-point");
            j.append(i == 0 ? "" : ",").append("{\"k\":").append(q(d.kind)).append(",\"kw\":").append(q(AntModel.kindWord(d)))
                    .append(",\"n\":").append(q(d.kind.equals("file") ? "(top level) " + d.file.rel : d.name))
                    .append(",\"f\":").append(fileIds.get(d.file)).append(",\"l\":").append(d.line())
                    .append(",\"if\":").append(q(target ? n.attr("if") : null))
                    .append(",\"un\":").append(q(target ? n.attr("unless") : null))
                    .append(",\"dep\":").append(q(target ? n.attr("depends") : null))
                    .append(",\"desc\":").append(q(n.attr("description")))
                    .append(",\"cb\":").append(q(callbackStage(d)))
                    .append(",\"cls\":").append(q(AntModel.first(n.attr("classname"), n.attr("resource"), null)))
                    .append(",\"code\":").append(q(d.kind.equals("file") ? topCode(outline, d) : outline.def(n)));
            j.append(",\"calls\":[");
            for (int c = 0; c < d.calls.size(); c++) {
                AntModel.Call call = d.calls.get(c);
                j.append(c == 0 ? "" : ",").append("{\"t\":").append(q(call.type)).append(",\"n\":").append(q(call.toName))
                        .append(",\"c\":").append(q(call.condition)).append(",\"l\":").append(call.node.line)
                        .append(",\"dyn\":").append(call.dynamic).append(",\"to\":[");
                for (int t = 0; t < call.targets.size(); t++)
                    j.append(t == 0 ? "" : ",").append(ids.get(call.targets.get(t)));
                j.append("]}");
            }
            j.append("],\"by\":[");
            Set<String> seen = new LinkedHashSet<>();
            for (AntModel.Call call : d.callers) {
                Integer from = ids.get(call.from);
                if (from == null || !seen.add(from + "|" + call.type + "|" + call.condition)) continue;
                j.append(seen.size() == 1 ? "" : ",").append("{\"from\":").append(from).append(",\"t\":")
                        .append(q(call.type)).append(",\"c\":").append(q(call.condition)).append(",\"l\":")
                        .append(call.node.line).append('}');
            }
            j.append("]}");
        }
        j.append("]}");
        // keep "</script>" and similar out of the embedded JSON
        String data = j.toString().replace("<", "\\u003c").replace(">", "\\u003e").replace("&", "\\u0026");
        return HTML_HEAD + "<script id=\"data\" type=\"application/json\">" + data + "</script>\n" + SCRIPT + "</body></html>\n";
    }

    /**
     * For a definition in a buildcallbacks.xml named "&lt;ext&gt;_&lt;stage&gt;" the stage (e.g. "before_build"), else null.
     * The extension name is the folder of the file when the name starts with it, else the part before the first '_'.
     */
    static String callbackStage(AntModel.Def d) {
        String rel = d.file.rel.replace('\\', '/');
        if (!rel.toLowerCase(java.util.Locale.ROOT).endsWith("buildcallbacks.xml") || d.kind.equals("file")) return null;
        String[] parts = rel.split("/");
        String folder = parts.length > 1 ? parts[parts.length - 2] : "";
        if (!folder.isEmpty() && d.name.startsWith(folder + "_")) return d.name.substring(folder.length() + 1);
        int i = d.name.indexOf('_');
        return i > 0 && i < d.name.length() - 1 ? d.name.substring(i + 1) : null;
    }

    private static String topCode(Outline outline, AntModel.Def d) {
        StringBuilder o = new StringBuilder();
        Set<XmlNode> tops = new LinkedHashSet<>();
        for (AntModel.Call c : d.calls) {
            XmlNode t = c.node;
            while (t.parent != null && t.parent.parent != null) t = t.parent;
            tops.add(t);
        }
        for (XmlNode t : tops) o.append(outline.def(t));
        return o.toString();
    }

    private static String q(String s) {
        if (s == null) return "null";
        StringBuilder b = new StringBuilder(s.length() + 2).append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                default -> {
                    if (c < 0x20 || c == 0x2028 || c == 0x2029) b.append(String.format("\\u%04x", (int) c));
                    else b.append(c);
                }
            }
        }
        return b.append('"').toString();
    }

    private static final String HTML_HEAD = """
            <!DOCTYPE html>
            <html lang="ko">
            <head>
            <meta charset="utf-8">
            <title>Ant 빌드 지도</title>
            <style>
            *{box-sizing:border-box}
            body{margin:0;font:13px/1.45 "Segoe UI","Malgun Gothic",sans-serif;color:#1f2328;background:#f6f8fa}
            header{display:flex;gap:16px;align-items:center;padding:8px 14px;background:#24292f;color:#fff;height:48px}
            header h1{font-size:16px;margin:0;white-space:nowrap}
            header .stats{opacity:.8;font-size:12px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
            header input{margin-left:auto;width:280px;padding:5px 8px;border-radius:6px;border:0}
            main{display:grid;grid-template-columns:300px minmax(0,1fr) minmax(0,42%);height:calc(100vh - 48px)}
            main>*{overflow:auto;padding:10px 12px}
            #left{background:#fff;border-right:1px solid #d0d7de}
            #center{border-right:1px solid #d0d7de}
            #right{background:#fff}
            h2{font-size:13px;margin:14px 0 6px;color:#57606a}
            h2:first-child{margin-top:2px}
            .note{color:#57606a;font-size:12px;margin:2px 0 8px}
            .item{display:block;padding:2px 6px;border-radius:4px;cursor:pointer;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
            .item:hover{background:#eaeef2}
            .item.sel{background:#ddf4ff}
            .item small,.row small{color:#6e7781}
            details.file>summary{cursor:pointer;padding:2px 0;font-weight:600;word-break:break-all}
            details.file>div{margin-left:10px}
            .k{display:inline-block;min-width:20px;padding:0 4px;margin-right:4px;border-radius:3px;font-size:10px;font-weight:700;color:#fff;text-align:center;vertical-align:1px}
            .k-target{background:#0969da}.k-extension-point{background:#8250df}.k-macrodef{background:#1a7f37}
            .k-presetdef,.k-scriptdef{background:#0f766e}.k-taskdef,.k-typedef,.k-taskdef-resource,.k-typedef-resource{background:#6e7781}
            .k-file{background:#9a6700}.k-none{background:#cf222e}
            .tb{display:flex;gap:6px;align-items:center;margin-bottom:8px;flex-wrap:wrap}
            .tb b{font-size:14px}
            button{font:inherit;font-size:12px;padding:2px 8px;border:1px solid #d0d7de;border-radius:6px;background:#fff;cursor:pointer}
            button:hover{background:#f3f4f6}
            .legend{font-size:12px;color:#57606a;margin:0 0 10px;padding:6px 8px;background:#fff;border:1px solid #d0d7de;border-radius:6px}
            .legend span{margin-right:10px;white-space:nowrap}
            ul.tree,ul.tree ul{list-style:none;margin:0;padding-left:18px}
            ul.tree{padding-left:0}
            ul.tree ul{border-left:1px dotted #afb8c1;margin-left:6px;padding-left:12px}
            .row{display:flex;gap:6px;align-items:baseline;padding:1px 4px;border-radius:4px;cursor:pointer;white-space:nowrap}
            .row:hover{background:#eaeef2}
            .row.sel{background:#ddf4ff}
            .tw{width:12px;color:#57606a;flex:none;text-align:center}
            .via{font-size:11px;padding:0 5px;border-radius:9px;background:#eaeef2;color:#424a53;flex:none}
            .via-depends{background:#ddf4ff;color:#0550ae}.via-antcall,.via-antcallback,.via-runtarget,.via-ant,.via-subant,.via-antfetch,.via-foreach{background:#fbefff;color:#6639ba}
            .via-macro,.via-presetdef,.via-script{background:#dafbe1;color:#116329}.via-callback{background:#fff1e5;color:#953800}
            .via-task{background:#eaeef2;color:#424a53}.via-extension-of{background:#f5e8ff;color:#6639ba}
            .cond{font-size:11px;padding:0 5px;border-radius:3px;background:#fff8c5;border:1px solid #d4a72c;color:#633c01;white-space:nowrap}
            .tcond{background:#ffebe9;border-color:#ff8182;color:#82071e}
            .dim{color:#8c959f}
            .bad{color:#cf222e}
            .name{font-weight:600}
            dl{display:grid;grid-template-columns:max-content 1fr;gap:3px 10px;margin:6px 0 10px}
            dt{color:#57606a}dd{margin:0;word-break:break-all}
            pre{background:#f6f8fa;border:1px solid #d0d7de;border-radius:6px;padding:8px;font:12px/1.5 Consolas,"D2Coding",monospace;overflow:auto;white-space:pre}
            pre a{color:#0969da;cursor:pointer;text-decoration:underline}
            pre .hit{background:#fff8c5;outline:1px solid #d4a72c}
            .mk{color:#bc4c00;font-size:11px;flex:none}
            .list div{padding:1px 0}
            .list a{color:#0969da;cursor:pointer}
            .empty{color:#57606a;padding:20px}
            </style>
            </head>
            <body>
            <header><h1>Ant 빌드 지도</h1><span class="stats" id="stats"></span>
            <input id="q" placeholder="찾기: 이름과 코드 안 (예: commonweb)" autocomplete="off"></header>
            <main><nav id="left"></nav><section id="center"></section><aside id="right"></aside></main>
            """;

    private static final String SCRIPT = """
            <script>
            (function(){
            const D=JSON.parse(document.getElementById('data').textContent);
            const defs=D.defs, files=D.files;
            const $=id=>document.getElementById(id);
            function el(tag,cls,text){const e=document.createElement(tag);if(cls)e.className=cls;if(text!=null)e.textContent=text;return e;}
            const VIA={depends:'먼저 실행 depends',antcall:'antcall',antcallback:'antcallback',antfetch:'antfetch',runtarget:'runtarget',
              ant:'다른 빌드 ant',subant:'subant',foreach:'foreach',macro:'매크로',presetdef:'presetdef',script:'scriptdef',
              task:'Java task',callback:'콜백','extension-of':'확장 extensionOf'};
            const KW={target:'target','extension-point':'EP',macrodef:'macro',presetdef:'preset',scriptdef:'script',taskdef:'task',
              typedef:'type','taskdef-resource':'task','typedef-resource':'type',file:'file'};
            function kindBadge(d){const k=el('span','k k-'+d.k,KW[d.k]||d.k);k.title=d.k;return k;}
            function where(d){return files[d.f].rel+':'+d.l;}
            function isTarget(d){return d.k==='target'||d.k==='extension-point';}
            let selected=null, treeRoot=null;

            // ---------------- search: names and pseudo-code (attributes, values, script text)
            let QV='';const lc=defs.map(d=>(d.code||'').toLowerCase());let hitMemo={},leadMemo={};
            function nameHit(id){return QV!==''&&defs[id].n.toLowerCase().includes(QV);}
            function codeHits(id){if(QV==='')return 0;if(!(id in hitMemo)){let n=0;
              if(lc[id].includes(QV))lc[id].split('\\n').forEach(l=>{if(l.includes(QV))n++;});hitMemo[id]=n;}return hitMemo[id];}
            function matches(id){return nameHit(id)||codeHits(id)>0;}
            // true when this definition or anything it calls (directly or further down) matches
            function leads(id){if(QV==='')return false;if(id in leadMemo)return leadMemo[id];leadMemo[id]=false;
              let r=matches(id);if(!r)for(const c of defs[id].calls){if(c.to.some(leads)){r=true;break;}}
              return leadMemo[id]=r;}
            function setQuery(v){QV=v.trim().toLowerCase();hitMemo={};leadMemo={};}

            // ---------------- header
            const nT=defs.filter(isTarget).length, nM=defs.filter(d=>['macrodef','presetdef','scriptdef'].includes(d.k)).length;
            let nC=0,nU=0;defs.forEach(d=>d.calls.forEach(c=>{nC++;if(!c.to.length)nU++;}));
            $('stats').textContent='파일 '+files.length+' · target '+nT+' · 매크로 '+nM+' · 호출 '+nC+(nU?' (못 찾음 '+nU+')':'')+' · '+D.roots.join(', ');

            // ---------------- left
            function item(id,extra){const d=defs[id];const a=el('a','item');a.dataset.id=id;a.append(kindBadge(d),d.n);
              if(extra){a.append(' ',el('small',null,extra));}a.title=d.n+'  ['+where(d)+']'+(d.desc?'\\n'+d.desc:'');
              a.onclick=()=>select(id,true);return a;}
            function buildLeft(){
              const L=$('left');L.textContent='';
              if(QV){const byName=[],byCode=[];
                defs.forEach((d,i)=>{if(nameHit(i))byName.push(i);else if(codeHits(i))byCode.push(i);});
                L.append(el('div','note','가운데 트리에서 ● = 여기에 일치, ○ = 이것이 부르는 것 안쪽에 일치. 일치하는 곳까지 자동으로 펼칩니다.'));
                L.append(el('h2',null,'이름에서 찾음 ('+byName.length+')'));
                byName.forEach(i=>L.append(item(i,files[defs[i].f].rel)));
                L.append(el('h2',null,'코드 안에서 찾음 ('+byCode.length+')'));
                L.append(el('div','note','속성 값, 경로, script 본문 등. 오른쪽 의사 코드에서 노란 줄이 일치한 곳입니다.'));
                byCode.forEach(i=>L.append(item(i,codeHits(i)+'줄 · '+files[defs[i].f].rel)));
                if(!byName.length&&!byCode.length)L.append(el('div','note','없습니다.'));markSel();return;}
              const defaults=[];files.forEach((f,fi)=>{if(f.def)defs.forEach((d,i)=>{if(d.f===fi&&isTarget(d)&&d.n===f.def)defaults.push(i);});});
              if(defaults.length){L.append(el('h2',null,'기본 target (ant만 입력하면 실행)'));defaults.forEach(i=>L.append(item(i,files[defs[i].f].rel)));}
              const main=[],roots=[];
              defs.forEach((d,i)=>{if(!isTarget(d))return;if(d.desc)main.push(i);else if(!d.by.length)roots.push(i);});
              const byName=(a,b)=>defs[a].n.localeCompare(defs[b].n);
              L.append(el('h2',null,'주요 target ('+main.length+')'));
              L.append(el('div','note','description이 있는 target. ant -p 에 나오는, 사람이 직접 실행하라고 만든 target입니다.'));
              main.sort(byName).forEach(i=>L.append(item(i)));
              L.append(el('h2',null,'아무도 부르지 않는 target ('+roots.length+')'));
              L.append(el('div','note','설명은 없지만 다른 곳에서 호출되지 않는 target. 직접 실행하거나 Java·동적 이름으로 불리는 것일 수 있습니다.'));
              roots.sort(byName).forEach(i=>L.append(item(i)));
              L.append(el('h2',null,'파일별 ('+files.length+')'));
              files.forEach((f,fi)=>{const det=el('details','file');const s=el('summary',null,f.rel);s.title=f.path;det.append(s);
                const box=el('div');det.append(box);
                det.addEventListener('toggle',()=>{if(det.open&&!box.childElementCount){
                  defs.forEach((d,i)=>{if(d.f===fi)box.append(item(i,':'+d.l));});}},{once:false});
                L.append(det);});
              markSel();
            }
            function markSel(){document.querySelectorAll('.item,.row').forEach(e=>e.classList.toggle('sel',+e.dataset.id===selected));}
            let qTimer=null;
            $('q').addEventListener('input',()=>{clearTimeout(qTimer);qTimer=setTimeout(()=>{setQuery($('q').value);buildLeft();
              if(treeRoot!=null)drawTree(treeRoot);if(selected!=null)showDetail(selected);},250);});

            // ---------------- center: call tree
            function viaBadge(t){const b=el('span','via via-'+t,VIA[t]||t);b.title='호출 방식: '+t;return b;}
            function condBadge(c,cls){const b=el('span','cond '+(cls||''),c);b.title='이 조건일 때만 실행';return b;}
            function rowFor(id,via,hasKids,note){
              const d=defs[id];const r=el('div','row');r.dataset.id=id;
              const tw=el('span','tw',hasKids?'▸':'');r.append(tw);
              if(matches(id)){const m=el('span','mk','●');m.title='여기에 일치';r.append(m);}
              else if(leads(id)){const m=el('span','mk','○');m.title='이것이 부르는 것 안쪽에 일치';r.append(m);}
              if(via)r.append(viaBadge(via.t));
              r.append(kindBadge(d),el('span','name',d.n),el('small',null,where(d)));
              if(d.if)r.append(condBadge('target if '+d.if,'tcond'));
              if(d.un)r.append(condBadge('target unless '+d.un,'tcond'));
              if(via&&via.c)r.append(condBadge(via.c));
              if(note)r.append(el('span','dim',note));
              return r;
            }
            function leafRow(text,cls,via){const r=el('div','row');r.append(el('span','tw',''));if(via)r.append(viaBadge(via.t));
              r.append(el('span',cls,text));if(via&&via.c)r.append(condBadge(via.c));
              if(via)r.append(el('small',null,'line '+via.l));return r;}
            function node(id,via,depth,expanded,open){
              const li=el('li');const d=defs[id];
              const kids=d.calls.length>0;
              if(expanded.has(id)){li.append(rowFor(id,via,false,kids?'  ↑ 위에서 이미 펼침':''));
                li.firstChild.onclick=()=>select(id,false);return li;}
              expanded.add(id);
              const r=rowFor(id,via,kids);li.append(r);
              if(!kids){r.onclick=()=>select(id,false);return li;}
              const ul=el('ul');li.append(ul);
              d.calls.forEach(c=>{
                if(!c.to.length){const li0=el('li');ul.append(li0);li0.append(leafRow(c.n+(c.dyn?'   (이름이 ${…}라서 실행할 때 정해짐)':'   (스캔한 파일에 없음)'),c.dyn?'dim':'bad',c));return;}
                if(c.t==='task'){const t=defs[c.to[0]];const li2=el('li');
                  const rr=leafRow(c.n+(t.cls?'   → Java 클래스 '+t.cls:''),'',c);rr.onclick=()=>select(c.to[0],false);li2.append(rr);ul.append(li2);return;}
                if(c.to.length>1){const li2=el('li');const g=leafRow('*_'+c.n+'  ('+c.to.length+'개 정의 중 하나 이상)','name',c);
                  g.firstChild.textContent='▸';li2.append(g);const u2=el('ul');li2.append(u2);
                  c.to.forEach(t=>u2.append(node(t,null,depth+2,expanded,leads(t))));
                  const go=c.to.some(leads);if(go){g.insertBefore(el('span','mk','○'),g.children[1]);}
                  u2.style.display=go?'':'none';g.firstChild.textContent=go?'▾':'▸';g.onclick=()=>{const o=u2.style.display==='none';u2.style.display=o?'':'none';g.firstChild.textContent=o?'▾':'▸';};
                  ul.append(li2);return;}
                ul.append(node(c.to[0],c,depth+1,expanded,QV?leads(c.to[0]):depth+1<2));
              });
              ul.style.display=open?'':'none';r.firstChild.textContent=open?'▾':'▸';
              r.onclick=e=>{const o=ul.style.display==='none';ul.style.display=o?'':'none';r.firstChild.textContent=o?'▾':'▸';select(id,false);};
              return li;
            }
            function drawTree(id){
              treeRoot=id;const C=$('center');C.textContent='';const d=defs[id];
              const tb=el('div','tb');tb.append(el('b',null,'호출 트리: '),kindBadge(d),el('b',null,d.n));
              const ex=el('button',null,'모두 펼치기'),co=el('button',null,'모두 접기');
              ex.onclick=()=>toggleAll(true);co.onclick=()=>toggleAll(false);tb.append(ex,co);C.append(tb);
              const lg=el('div','legend');lg.append(el('div',null,'위에서 아래로 읽으면 실행 순서입니다. ▸를 누르면 펼쳐집니다.'));
              [[viaBadge('depends'),'target 본문보다 먼저, 한 번만 실행'],[viaBadge('antcall'),'그 자리에서 target을 실행'],
               [viaBadge('macro'),'매크로 본문이 그 자리에서 실행'],[viaBadge('callback'),'각 확장의 buildcallbacks.xml에 있는 <확장명>_<단계> 매크로(또는 target)'],
               [condBadge('IF …'),'이 조건일 때만 실행'],[condBadge('target if …','tcond'),'프로퍼티가 없으면 target 본문을 건너뜀']]
                .forEach(([b,t])=>{const x=el('div');x.append(b,' ',t);lg.append(x);});
              C.append(lg);
              const ul=el('ul','tree');ul.append(node(id,null,0,new Set(),true));C.append(ul);markSel();
            }
            function toggleAll(open){document.querySelectorAll('#center ul.tree ul').forEach(u=>{u.style.display=open?'':'none';
              const r=u.previousElementSibling;if(r&&r.firstChild&&r.firstChild.classList.contains('tw'))r.firstChild.textContent=open?'▾':'▸';});}

            // ---------------- right: detail
            function link(id,text){const a=el('a',null,text||defs[id].n);a.onclick=()=>select(id,false);a.title=where(defs[id]);return a;}
            function showDetail(id){
              const R=$('right');R.textContent='';const d=defs[id];const f=files[d.f];
              const h=el('div','tb');h.append(kindBadge(d),el('b',null,d.n));
              if(isTarget(d)||d.calls.length){const b=el('button',null,'이 정의부터 트리 그리기');b.onclick=()=>drawTree(id);h.append(b);}
              R.append(h);
              const dl=el('dl');const add=(k,v)=>{if(v==null||v==='')return;dl.append(el('dt',null,k));const dd=el('dd');
                if(v instanceof Node)dd.append(v);else dd.textContent=v;dl.append(dd);};
              add('설명',d.desc);add('파일',f.rel+' ('+d.l+'행)');add('전체 경로',f.path);add('project',f.project);
              add('depends',d.dep);add('if',d.if?d.if+'  (이 프로퍼티가 있을 때만 본문 실행)':null);
              add('unless',d.un?d.un+'  (이 프로퍼티가 있으면 본문 건너뜀)':null);add('Java 클래스',d.cls);
              R.append(dl);
              R.append(el('h2',null,'이것을 부르는 곳 ('+d.by.length+')'));
              const by=el('div','list');
              if(!d.by.length&&d.cb){const ext=d.n.substring(0,d.n.length-d.cb.length-1);
                by.append(el('div','cond','buildcallbacks.xml의 빌드 콜백입니다. 플랫폼 빌드는 확장명("'+ext+'")과 단계 이름("'+d.cb
                  +'")을 실행 중에 이어 붙여 부르기 때문에, "'+d.n+'"라는 완성된 이름으로 부르는 곳은 xml·Java 어디에도 안 나올 수 있습니다. '
                  +'찾기 칸에 단계 이름 "'+d.cb+'"를 넣으면 플랫폼 쪽에서 그 단계를 부르는 곳을 찾을 수 있습니다.'));}
              else if(!d.by.length)by.append(el('div','dim','스캔한 파일 안에는 없습니다. 직접 실행하거나 Java 코드·동적 이름으로 불릴 수 있습니다.'));
              d.by.forEach(b=>{const x=el('div');x.append(viaBadge(b.t),' ',link(b.from),' ',el('small',null,files[defs[b.from].f].rel+':'+b.l));
                if(b.c)x.append(' ',condBadge(b.c));by.append(x);});
              R.append(by);
              R.append(el('h2',null,'의사 코드 (왼쪽 숫자 = 원본 줄 번호, 밑줄 = 클릭하면 그 정의로 이동)'));
              const pre=el('pre');const byLine={};d.calls.forEach(c=>{if(c.to.length)(byLine[c.l]=byLine[c.l]||[]).push(c.to[0]);});
              let firstHit=null;
              (d.code||'').split('\\n').forEach((ln,i,arr)=>{if(i===arr.length-1&&ln==='')return;
                const m=ln.match(/^\\s*(\\d+)/);const ts=m&&byLine[m[1]];
                let e;
                if(ts){e=el('a',null,ln);e.onclick=()=>select(ts[0],false);e.title='→ '+defs[ts[0]].n;}
                else e=el('span',null,ln);
                if(QV&&ln.toLowerCase().includes(QV)){e.classList.add('hit');if(!firstHit)firstHit=e;}
                pre.append(e,'\\n');});
              R.append(pre);R.scrollTop=0;
              if(firstHit)firstHit.scrollIntoView({block:'center'});
            }
            function select(id,redraw){selected=id;if(redraw&&(defs[id].calls.length||treeRoot==null))drawTree(id);showDetail(id);markSel();}

            buildLeft();
            let start=-1;
            for(let fi=0;fi<files.length&&start<0;fi++){const f=files[fi];if(!f.def||!/(^|\\/)build\\.xml$/.test(f.rel))continue;
              start=defs.findIndex(d=>d.f===fi&&isTarget(d)&&d.n===f.def);}
            if(start<0)start=defs.findIndex(d=>isTarget(d)&&d.desc);
            if(start<0)start=defs.findIndex(isTarget);
            if(start>=0)select(start,true);else $('center').append(el('div','empty','target이 없습니다.'));
            })();
            </script>
            """;
}

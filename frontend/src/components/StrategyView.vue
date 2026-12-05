<template>
  <div class="strategy-grid">
    <section class="doc-card">
      <h3><span class="num-badge">1</span>问题拆解：六类约束，两种硬度</h3>
      <table class="tradeoff-table">
        <thead><tr><th>要求</th><th>建模方式</th><th>硬度</th></tr></thead>
        <tbody>
          <tr>
            <td>同场景戏连拍省转场</td>
            <td>每个拍摄场景构成一个连续 Block，块内装箱到拍摄日；转场数进入成本（1.2 万/次）。16 个场景的理论下界就是 15 次切换，默认方案恰好达到。</td>
            <td><span class="pill soft">结构+成本</span></td>
          </tr>
          <tr>
            <td>主演按天计酬、进组到杀青都算</td>
            <td>演员成本 = 日酬 ×（末次出场日历日 − 首次出场日历日 + 1），<b>含中间休整/转场间隔</b>。日酬本身就是权重：男主 12 万/天，压他 1 天等于省 12 万。</td>
            <td><span class="pill soft">目标函数</span></td>
          </tr>
          <tr>
            <td>高片酬档期压最紧</td>
            <td>三重杠杆：高片酬场次优先装箱到块内最前日；块顺序邻域搜索把该演员的 7 个场景块连成紧凑窗口；甘特图可核对。默认方案男主跨度约 50 天（朴素顺序约 104 天）。</td>
            <td><span class="pill soft">目标函数</span></td>
          </tr>
          <tr>
            <td>童星每日拍摄时长上限</td>
            <td>硬约束：9 岁小豆 6h/日、12 岁朵朵 8h/日，装箱与所有邻域移动都校验；童星场次种子数据只排日戏；通告单逐人列当日工时。</td>
            <td><span class="pill hard">硬约束</span></td>
          </tr>
          <tr>
            <td>外景留雨天替补内景</td>
            <td>每个外景日 1:1 配对一个<b>未来的</b>、工时足够的雨备内景日；配对成本含距离与超窗附加；看板可一键“两日互换”执行预案。</td>
            <td><span class="pill hard">覆盖硬目标</span></td>
          </tr>
          <tr>
            <td>夜戏后第二天不能早班</td>
            <td>日历展开时：含夜戏的拍摄日若次日是纯日戏早班，自动插入 1 个休整日历日（次日 call 推迟）；连续夜戏日都是晚班 call（14:00 集合），允许相连。</td>
            <td><span class="pill hard">规则强制</span></td>
          </tr>
          <tr>
            <td>演员档期窗口</td>
            <td>合约可用日期作为硬校验（男主窗口至 5/15、周医生仅 3 月）；越界计 10 亿/条罚分，优化器必须消除。</td>
            <td><span class="pill hard">硬约束</span></td>
          </tr>
        </tbody>
      </table>
    </section>

    <section class="doc-card">
      <h3><span class="num-badge">2</span>取舍判断：为什么这样配权重</h3>
      <p>排期没有唯一最优，只有<b>剧组愿意为什么付钱</b>。系统把所有取舍统一到“元”口径的目标函数，滑块可改权重：</p>
      <table class="tradeoff-table">
        <thead><tr><th>成本项</th><th>默认单价</th><th>判断依据</th></tr></thead>
        <tbody>
          <tr><td>演员档期成本</td><td>真实日酬 × 跨度</td><td>主演片酬是剧组最大可变支出，且“从进组到杀青”意味着空等也花钱——因此它天然主导排序，高片酬自动最紧。</td></tr>
          <tr><td>剧组基础运营</td><td>3 万/日历日</td><td>班底、设备、场地按日发生；夜戏周转插入的休整日也被计入，避免为了局部顺序无端拉长周期。</td></tr>
          <tr><td>转场</td><td>1.2 万/次</td><td>车队、布景拆装、人工与半天损耗的量级；但同场景成块已把它压到理论下界，所以它主要影响“是否允许偶尔跨块微调”。</td></tr>
          <tr><td>雨备缺口</td><td>10 万/工时</td><td>一个外景日遇雨停拍的真实损失（几百人班底）远大于提前安排内景的成本，故未覆盖按硬违规处理。</td></tr>
          <tr><td>雨备距离/超窗</td><td>3 千/日 + 超 6 日 2 万/日</td><td>雨备必须是“近期能互换的未来日”；隔两三周的配对在操作上等于没有预案，因此用附加成本逼出内外景交错的块序。</td></tr>
        </tbody>
      </table>
      <p style="margin-top:10px">
        <b>典型权衡示例：</b>把男主的 7 个场景块聚成连续窗口，可能让某个外景块与它的棚内雨备相隔稍远；
        默认口径下演员成本（百万级）优先，雨备仍保证“有配对、工时够、可一键互换”，远距离配对以黄色预警列出，
        统筹可把“雨天保障”权重拉到 1.5~2 重排，或在看板手动拖拽微调。
      </p>
    </section>

    <section class="doc-card">
      <h3><span class="num-badge">3</span>后端算法（Java 17 + Spring Boot，无求解器重依赖）</h3>
      <ul>
        <li><b>数据：</b>确定性种子生成《雾港追光》290 场 / 16 场景 / 24 演员（含 2 童星、1 位 12 万/天且窗口紧张的男主），每次结果可复现。</li>
        <li><b>构造：</b>同场景成块；场次按“出场演员最高日酬优先”排序后首次适应装箱，容量 10h 与童星上限为硬检查——高价值演员的戏自然集中在块内最前的拍摄日。</li>
        <li><b>块序：</b>贪心插入（逐块选使完整目标最优的位置）→ 枚举全部相邻块交换 + 随机移位的邻域下降 → 从全局最优扰动重启。</li>
        <li><b>日内微调：</b>块内场次移动/互换，且只接受不破坏容量与童星约束的操作；最后逐块用两种装箱策略抛光。</li>
        <li><b>总装：</b>同一 <code>LayoutEngine</code> 负责日历展开、呼叫时间推演、雨备配对、演员跨度、违规与成本——自动排期和手动拖拽走同一套口径。</li>
        <li><b>规模与耗时：</b>约 3 千次完整评估，本机 2~4 秒；硬违规每条 10 亿罚分，保证返回的最优解可行。</li>
      </ul>
    </section>

    <section class="doc-card">
      <h3><span class="num-badge">4</span>前端与交互</h3>
      <ul>
        <li><b>排期看板：</b>日列 × 场次条，HTML5 拖拽可跨日/插入任意位置，支持“拖到末尾新建拍摄日”；每条另有“移动到…”下拉兜底（触屏/无障碍）。</li>
        <li><b>实时校验：</b>拖拽后后端重算，容量/童星/档期/场景不一致等问题直接标在日列与通告单上。</li>
        <li><b>通告单：</b>按日生成：场次顺序与时间轴、每位演员按首场倒推的呼叫时间、童星工时、雨备预案、统筹备注与签字栏，支持浏览器打印/PDF。</li>
        <li><b>演员档期：</b>甘特图展示进组→杀青计费跨度、合约窗口、实际拍摄日点阵与成本排行。</li>
        <li><b>雨备闭环：</b>外景日卡片显示配对内景日，“应用雨备”调用后端把两日整版内容互换并重新校验。</li>
        <li><b>权重实验：</b>右上角“自动排期”可调容量与四类权重，秒级重排，便于统筹对比不同取舍。</li>
      </ul>
    </section>

    <section class="doc-card" style="grid-column: 1 / -1">
      <h3><span class="num-badge">5</span>技术栈与运行</h3>
      <p>
        后端：Java 17、Spring Boot 3.5（REST + 内存状态）、JUnit 5 测试；前端：Vue 3 + Vite 6（原生 CSS，无重型组件库）。
        开发：后端 <code>cd backend &amp;&amp; mvn spring-boot:run</code>（:8080），前端 <code>cd frontend &amp;&amp; npm install &amp;&amp; npm run dev</code>（:5173，/api 代理）。
        一体运行：<code>cd frontend &amp;&amp; npm run build</code> 后启动后端，Spring Boot 直接托管 <code>frontend/dist</code>，浏览器打开 http://localhost:8080 即可。
        根目录 <code>./run.sh</code> 会自动构建前端并启动后端。
      </p>
    </section>
  </div>
</template>

<script setup>
import { store } from '../store'
// 策略页内容为静态方法论；store 仅用于保证将来可扩展为“当前参数”展示
void store
</script>

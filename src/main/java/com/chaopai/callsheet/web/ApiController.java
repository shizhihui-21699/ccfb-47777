package com.chaopai.callsheet.web;

import com.chaopai.callsheet.domain.StateView;
import com.chaopai.callsheet.domain.TradeoffRow;
import com.chaopai.callsheet.store.ApiException;
import com.chaopai.callsheet.store.StudioStore;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
public class ApiController {

    private final StudioStore store;

    public ApiController(StudioStore store) {
        this.store = store;
    }

    @GetMapping("/api/health")
    public Map<String, Object> health() {
        return Map.of("ok", true, "scenes", store.data().scenes.size(),
                "actors", store.data().actors.size(),
                "locations", store.data().locations.size(),
                "days", store.schedule.days.size());
    }

    /** 全量状态：剧本数据 + 当前排期 + 通告单 + 雨天预案 + 指标。 */
    @GetMapping("/api/state")
    public StateView state() {
        return store.state();
    }

    /** 自动排期。body 中权重可选；mode=global 强制全局重排，缺省时有锁定则局部优化。 */
    @PostMapping("/api/optimize")
    public StateView optimize(@RequestBody(required = false) OptimizeRequest req) {
        if (req == null) return store.optimize(null, null, null, null, null, null);
        return store.optimize(req.wTransition, req.wActor, req.wDay, req.wNight, req.mode, req.iterations);
    }

    /** 页面拖拽场次条：sceneId 移到 dayIndex（=当前天数表示新开一天）的 position。 */
    @PostMapping("/api/assign")
    public StateView assign(@RequestBody AssignRequest req) {
        if (req == null || req.sceneId == null) {
            throw new ApiException(400, "请求缺少 sceneId", List.of());
        }
        return store.assign(req.sceneId, req.dayIndex, req.position);
    }

    @PostMapping("/api/lock")
    public StateView lock(@RequestBody LockRequest req) {
        if (req == null || req.sceneId == null) {
            throw new ApiException(400, "请求缺少 sceneId", List.of());
        }
        return store.setLock(req.sceneId, !Boolean.FALSE.equals(req.locked));
    }

    /** 雨天演练：把指定外景日与窗口内景替补对调。 */
    @PostMapping("/api/weather/swap")
    public StateView weatherSwap(@RequestBody WeatherRequest req) {
        if (req == null || req.dayIndex == null) {
            throw new ApiException(400, "请求缺少 dayIndex", List.of());
        }
        return store.weatherSwap(req.dayIndex);
    }

    @PostMapping("/api/weather/undo")
    public StateView weatherUndo() {
        return store.weatherUndo();
    }

    @PostMapping("/api/reset")
    public StateView reset() {
        return store.reset();
    }

    /** 三种取舍策略的对比指标。 */
    @GetMapping("/api/tradeoff")
    public List<TradeoffRow> tradeoff() {
        return store.tradeoff();
    }

    // —— 请求体 ——
    public static class OptimizeRequest {
        public Double wTransition;
        public Double wActor;
        public Double wDay;
        public Double wNight;
        public String mode;
        public Integer iterations;
    }

    public static class AssignRequest {
        public String sceneId;
        public Integer dayIndex;
        public Integer position;
    }

    public static class LockRequest {
        public String sceneId;
        public Boolean locked;
    }

    public static class WeatherRequest {
        public Integer dayIndex;
    }
}

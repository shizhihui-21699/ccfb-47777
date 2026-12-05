package com.crewcall.web;

import com.crewcall.model.Schedule;
import com.crewcall.service.ScheduleService;
import com.crewcall.web.dto.MoveRequest;
import com.crewcall.web.dto.OptimizeRequest;
import com.crewcall.web.dto.ProjectView;
import com.crewcall.web.dto.RainSwapRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 通告单排期 REST API。前端 Vue 页面通过这些接口获取数据、触发自动排期与拖拽改排。
 */
@RestController
@RequestMapping("/api")
public class ScheduleController {

    private final ScheduleService scheduleService;

    public ScheduleController(ScheduleService scheduleService) {
        this.scheduleService = scheduleService;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of("status", "ok", "app", "crew-call-scheduler");
    }

    /** 项目基础数据：演员 / 场景 / 290 场剧本 / 当前配置。 */
    @GetMapping("/project")
    public ProjectView project() {
        return scheduleService.project();
    }

    /** 当前排期（看板完整状态：日列、时间轴、雨备、演员跨度、违规、指标）。 */
    @GetMapping("/schedule")
    public Schedule schedule() {
        return scheduleService.current();
    }

    /** 自动优化整部戏的拍摄顺序；body 可带权重/容量等覆盖参数。 */
    @PostMapping("/schedule/optimize")
    public Schedule optimize(@RequestBody(required = false) OptimizeRequest request) {
        return scheduleService.optimize(request);
    }

    /** 拖拽场次到目标拍摄日（targetDayIndex=-1 新建日）。 */
    @PostMapping("/schedule/move")
    public Schedule move(@RequestBody MoveRequest request) {
        return scheduleService.moveScene(request);
    }

    /** 对某个外景日应用雨天预案（与配对内景日互换内容）。 */
    @PostMapping("/schedule/rain-swap")
    public Schedule rainSwap(@RequestBody RainSwapRequest request) {
        if (request == null || request.dayIndex == null) {
            throw new IllegalArgumentException("dayIndex 不能为空");
        }
        return scheduleService.applyRainSwap(request.dayIndex);
    }

    /** 恢复默认权重并重新自动排期。 */
    @PostMapping("/schedule/reset")
    public Schedule reset() {
        return scheduleService.resetToDefault();
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> handleBadRequest(IllegalArgumentException ex) {
        return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage() == null ? "bad request" : ex.getMessage()));
    }
}

package com.medops.api.controller;

import com.medops.persistence.entity.AlertEntity;
import com.medops.persistence.entity.DeviceEntity;
import com.medops.persistence.repository.AlertRepository;
import com.medops.persistence.repository.DeviceRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 设备管理控制器，提供设备基本信息查询和设备活跃告警查询。
 * 当前为只读接口（查询场景），设备的写入通过数采服务完成，不经过本控制器。
 */
@RestController
@RequestMapping("/api/devices")
@RequiredArgsConstructor
@Tag(name = "Devices", description = "Device management APIs")
public class DeviceController {

    private final DeviceRepository deviceRepository;
    private final AlertRepository alertRepository;

    @GetMapping
    @Operation(summary = "List all devices")
    public ResponseEntity<List<DeviceEntity>> listDevices() {
        return ResponseEntity.ok(deviceRepository.findAll());
    }

    @GetMapping("/{deviceId}")
    @Operation(summary = "Get device details")
    public ResponseEntity<DeviceEntity> getDevice(@PathVariable String deviceId) {
        return deviceRepository.findById(deviceId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    /**
     * 仅返回 OPEN 状态的活跃告警，过滤已解决告警，
     * 用于设备详情页展示当前需要关注的告警列表
     */
    @GetMapping("/{deviceId}/alerts")
    @Operation(summary = "Get active alerts for a device")
    public ResponseEntity<List<AlertEntity>> getAlerts(@PathVariable String deviceId) {
        return ResponseEntity.ok(alertRepository.findByDeviceIdAndStatus(deviceId, "OPEN"));
    }
}

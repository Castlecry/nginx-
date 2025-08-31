package org.redis.mybatis.Controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.lang.management.ManagementFactory;
import java.lang.management.OperatingSystemMXBean;
import java.lang.management.MemoryMXBean;
import java.lang.management.MemoryUsage;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

@RestController
public class SystemController {
    
    @Autowired
    @Qualifier("masterRedisTemplate")
    private RedisTemplate<String, Object> redisTemplate;
    
    // 可以调整这个阈值来改变负载判断的灵敏度
    private static final double CPU_LOAD_THRESHOLD = 0.5; // 50% CPU使用率
    private static final double MEMORY_LOAD_THRESHOLD = 0.6; // 60% 内存使用率
    private static final int QPS_THRESHOLD = 500; // 500 QPS阈值
    
    // 用于QPS统计
    private final AtomicInteger requestCount = new AtomicInteger(0);
    private final AtomicInteger qps = new AtomicInteger(0);
    
    public SystemController() {
        // 初始化QPS统计定时任务
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        scheduler.scheduleAtFixedRate(() -> {
            int count = requestCount.getAndSet(0);
            qps.set(count); // 每分钟重置一次请求计数
        }, 1, 1, TimeUnit.MINUTES);
    }
    
    @GetMapping("/getLoadStatus")
    public String getLoadStatus() {
        // 增加请求计数
        requestCount.incrementAndGet();
        
        // 获取系统CPU负载
        OperatingSystemMXBean osBean = ManagementFactory.getOperatingSystemMXBean();
        double systemLoadAverage = -1.0;
        
        if (osBean instanceof com.sun.management.OperatingSystemMXBean) {
            com.sun.management.OperatingSystemMXBean sunOsBean = 
                (com.sun.management.OperatingSystemMXBean) osBean;
            systemLoadAverage = sunOsBean.getSystemLoadAverage();
        }
        
        // 获取JVM内存使用情况
        MemoryMXBean memoryMXBean = ManagementFactory.getMemoryMXBean();
        MemoryUsage heapMemoryUsage = memoryMXBean.getHeapMemoryUsage();
        double memoryUsage = (double) heapMemoryUsage.getUsed() / heapMemoryUsage.getMax();
        
        // 获取当前QPS
        int currentQps = qps.get();
        
        // 判断是否为高负载（任一指标超过阈值）
        boolean isHighLoad = false;
        String reason = "";
        
        if (systemLoadAverage >= 0 && systemLoadAverage >= CPU_LOAD_THRESHOLD) {
            isHighLoad = true;
            reason = "CPU负载过高(" + systemLoadAverage + ")";
        } else if (memoryUsage >= MEMORY_LOAD_THRESHOLD) {
            isHighLoad = true;
            reason = "内存使用率过高(" + (memoryUsage * 100) + "%)";
        } else if (currentQps >= QPS_THRESHOLD) {
            isHighLoad = true;
            reason = "QPS过高(" + currentQps + ")";
        }
        
        String status = isHighLoad ? "high" : "low";
        System.out.println("系统负载状态: " + status + ", 原因: " + reason + ", CPU负载: " + systemLoadAverage + ", 内存使用率: " + (memoryUsage * 100) + "%, QPS: " + currentQps);
        
        return status;
    }
}

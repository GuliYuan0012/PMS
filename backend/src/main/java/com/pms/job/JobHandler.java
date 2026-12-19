package com.pms.job;

/** 定时任务处理器：返回本次执行结果说明（写入注册表 last_message 与执行记录）。 */
@FunctionalInterface
public interface JobHandler {

    String execute() throws Exception;
}

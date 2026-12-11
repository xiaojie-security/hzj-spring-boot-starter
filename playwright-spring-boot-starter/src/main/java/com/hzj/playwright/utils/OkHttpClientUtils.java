package com.hzj.playwright.utils;

import okhttp3.OkHttpClient;

import java.util.concurrent.TimeUnit;

/**
 * OkHttp 客户端持有者：全局单例 + 惰性加载。
 *
 * <p>用静态内部类 Holder 实现单例：JVM 在首次访问 {@link #getInstance()} 时才加载
 * Holder 类并创建实例，既是惰性的，又由类加载机制保证线程安全，不需要加锁或 volatile。
 * 客户端内部持有连接池与线程池，复用同一个实例才能避免每次探测都新建连接。</p>
 *
 * <p>默认超时与 {@code CdpConfig.DEFAULT_TIMEOUT_MILLIS} 保持一致。单次调用若有不同
 * 超时诉求（例如探测 CDP 端点时用配置里的建连超时），可用
 * {@code client.newCall(request).timeout(ms, TimeUnit.MILLISECONDS)} 覆盖，不影响单例本身。</p>
 */
public final class OkHttpClientUtils {

    /**
     * 默认连接 / 读取 / 写入 / 整次调用超时（毫秒）。
     */
    private static final long DEFAULT_TIMEOUT_MILLIS = 30_000L;

    private OkHttpClientUtils() {
    }

    /**
     * 获取全局唯一的 OkHttp 客户端，首次调用时创建。
     *
     * @return OkHttp 客户端单例
     */
    public static OkHttpClient getInstance() {
        return Holder.INSTANCE;
    }

    /**
     * 持有者模式：类装载时才创建实例。
     */
    private static final class Holder {
        private static final OkHttpClient INSTANCE = new OkHttpClient.Builder()
                .connectTimeout(DEFAULT_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
                .readTimeout(DEFAULT_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
                .writeTimeout(DEFAULT_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
                .callTimeout(DEFAULT_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
                .retryOnConnectionFailure(true)
                .build();
    }
}

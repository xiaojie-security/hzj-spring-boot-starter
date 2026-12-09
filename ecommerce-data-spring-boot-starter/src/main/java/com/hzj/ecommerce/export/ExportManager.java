package com.hzj.ecommerce.export;


import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 导出统一入口：按 {@link ExportFormat} 路由到具体策略，并负责落盘。
 *
 * <h2>它只是一个路由表，不是一个"超级策略"</h2>
 * <p>本类<b>不实现</b> {@link Export}。管理器一旦实现策略接口，外面就会出现两种用法
 * （"我要 CSV 策略" 与 "我要管理器"）混在一起、谁都能被当成策略注入的混乱局面；
 * 这里只暴露 {@link #encode} 与 {@link #write} 两个动作，职责单一。</p>
 *
 * <h2>装配</h2>
 * <p>构造器接收容器里所有 {@link Export} Bean。内置的 CSV / Excel / JSON 三个由
 * {@code EcommerceDataConfiguration} 注册；外部想加一种格式，只需自己声明一个
 * {@code @Bean Export}，无需改动本类。</p>
 *
 * <p>同一个格式注册两次会<b>启动期直接失败</b>：静默覆盖会让"为什么我的策略没生效"
 * 变成需要翻源码才能查清的问题。</p>
 */
public class ExportManager {

    private final Map<ExportFormat, Export> registry;

    /**
     * @param exports 容器中全部导出策略，可为空集合
     * @throws IllegalStateException 出现 null 策略、null 格式或同一格式重复注册
     */
    public ExportManager(Collection<Export> exports) {
        Map<ExportFormat, Export> map = new EnumMap<>(ExportFormat.class);
        if (exports != null) {
            for (Export export : exports) {
                if (export == null || export.format() == null) {
                    throw new IllegalStateException("导出策略缺少 format()，无法注册：" + export);
                }
                Export previous = map.putIfAbsent(export.format(), export);
                if (previous != null) {
                    throw new IllegalStateException("导出格式 " + export.format() + " 重复注册："
                            + previous.getClass().getName() + " 与 " + export.getClass().getName());
                }
            }
        }
        this.registry = Collections.unmodifiableMap(map);
    }

    /**
     * 已注册的格式，按枚举声明顺序。
     *
     * @return 不可变集合
     */
    public Set<ExportFormat> formats() {
        return Collections.unmodifiableSet(new java.util.LinkedHashSet<>(registry.keySet()));
    }

    /**
     * 是否支持该格式。
     *
     * @param format 格式，可为 null
     * @return true 表示已注册对应策略
     */
    public boolean supports(ExportFormat format) {
        return format != null && registry.containsKey(format);
    }

    /**
     * 编码为字节，不落盘。适合直接作为 HTTP 响应体返回。
     *
     * @param table  待导出的表
     * @param format 目标格式
     * @return 文件字节
     * @throws IllegalArgumentException 表为空或格式未注册
     */
    public byte[] encode(ExportTable table, ExportFormat format) {
        if (table == null) {
            throw new IllegalArgumentException("导出内容不能为空");
        }
        return strategy(format).encode(table);
    }

    /**
     * 按格式路由，并按 {@link Export#fileName(String)} 生成文件名后落盘。
     *
     * <p>父目录不存在时自动创建；同名文件<b>覆盖</b>，不做备份 —— 需要保留历史版本
     * 时由调用方在 {@code baseName} 里带时间戳。</p>
     *
     * @param table     待导出的表
     * @param format    目标格式
     * @param directory 目标目录，可为 null（等价于当前目录）
     * @param baseName  不含扩展名的基础名，为空时用表名
     * @return 实际写入的文件路径
     * @throws UncheckedIOException 目录创建或写入失败
     */
    public Path write(ExportTable table, ExportFormat format, Path directory, String baseName) {
        Export export = strategy(format);
        String name = (baseName == null || baseName.isBlank()) ? table.name() : baseName;
        Path dir = directory == null ? Path.of(".") : directory;
        return write(table, format, dir.resolve(export.fileName(name)));
    }

    /**
     * 写入指定路径，<b>既可以是完整文件路径，也可以是一个目录</b>。
     *
     * <h3>目录与文件怎么判定</h3>
     * <p>这是本类最容易踩的一处，规则按顺序判断，命中即止：</p>
     * <ol>
     *     <li>路径已存在且是目录 → 当成目录，自动拼 {@link Export#fileName(String)}；</li>
     *     <li>路径最后一段不含 {@code .}（如 {@code C:\Users\me\Desktop}、{@code ./out}）→ 当成目录；</li>
     *     <li>其余情况当成完整文件路径，写死这个名字，不追加扩展名。</li>
     * </ol>
     *
     * <p>之所以做这层判断：把目录误当文件传进来时，{@code Files.write} 会抛
     * {@code AccessDeniedException}，报错信息里只有一个路径，很容易被误判成"没有写权限"。</p>
     *
     * @param table  待导出的表
     * @param format 目标格式
     * @param path   目标文件或目标目录
     * @return 实际写入的文件路径
     * @throws IllegalArgumentException 表为空、格式未注册或路径为空
     * @throws UncheckedIOException     目录创建或写入失败
     */
    public Path write(ExportTable table, ExportFormat format, Path path) {
        if (path == null) {
            throw new IllegalArgumentException("导出路径不能为空");
        }
        byte[] bytes = encode(table, format);
        Path target = isDirectoryLike(path)
                ? path.resolve(strategy(format).fileName(table.name()))
                : path;
        return writeBytes(bytes, target);
    }

    /**
     * 判断路径是否应当被当作目录。
     *
     * @param path 用户传入的路径
     * @return true 表示按目录处理
     */
    private static boolean isDirectoryLike(Path path) {
        if (Files.isDirectory(path)) {
            return true;
        }
        Path fileName = path.getFileName();
        // 根路径（C:\ 或 /）没有文件名，只能当目录
        return fileName == null || fileName.toString().indexOf('.') < 0;
    }

    /**
     * 落盘：父目录不存在时自动创建，同名文件覆盖。
     *
     * @param bytes  文件内容
     * @param target 完整文件路径
     * @return 实际写入的文件路径
     * @throws UncheckedIOException 目录创建或写入失败
     */
    private Path writeBytes(byte[] bytes, Path target) {
        try {
            Path parent = target.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            return Files.write(target, bytes);
        } catch (IOException e) {
            throw new UncheckedIOException("导出文件写入失败：" + target.toAbsolutePath()
                    + "（若该路径是目录，请确认目录名不含扩展名，或用 "
                    + "write(table, format, directory, baseName)）", e);
        }
    }

    /**
     * 各格式对应的 Content-Type，便于控制器直接设置响应头。
     *
     * @return 格式 → Content-Type，顺序固定
     */
    public Map<ExportFormat, String> contentTypes() {
        Map<ExportFormat, String> types = new LinkedHashMap<>();
        registry.keySet().forEach(format -> types.put(format, format.contentType()));
        return Collections.unmodifiableMap(types);
    }

    private Export strategy(ExportFormat format) {
        if (format == null) {
            throw new IllegalArgumentException("导出格式不能为空，可选值：" + formats());
        }
        Export export = registry.get(format);
        if (export == null) {
            throw new IllegalArgumentException("未注册 " + format + " 的导出策略，当前可用：" + formats());
        }
        return export;
    }
}

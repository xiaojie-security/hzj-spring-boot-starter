package com.hzj.ecommerce.export;


/**
 * 导出策略：把一张已经排好列的二维表编码成目标格式的字节。
 *
 * <p>这个接口刻意<b>不接收商品实体</b>：实体到表的映射属于业务语义（哪些字段要导、列叫什么名字），
 * 放在各站点自己的导出类里（淘宝是
 * {@code com.hzj.ecommerce.core.taobao.export.TaobaoExports}）；格式只关心"表怎么变成文件"。
 * 两者分开后，新增一种格式不用碰任何商品代码，新增一种业务数据也不用碰任何格式代码。</p>
 *
 * <h2>实现约定</h2>
 * <ul>
 *     <li>实现类必须是<b>无状态</b>的：同一个 Bean 会被并发调用，不能把表或流存成字段。</li>
 *     <li>{@link #encode(ExportTable)} 只负责编码，不负责创建目录、不负责起文件名。</li>
 *     <li>编码失败要抛 {@link RuntimeException}（通常是 {@link java.io.UncheckedIOException}），
 *         不要返回空数组让调用方以为导出成功。</li>
 * </ul>
 *
 * <p>注册方式：声明为 Spring Bean 即可，{@link ExportManager} 会按 {@link #format()} 收集。
 * 同一个格式被注册两次会在启动期直接失败（见 {@link ExportManager#ExportManager}）。</p>
 */
public interface Export {

    /**
     * 本策略支持的格式，同时作为注册键。
     *
     * @return 格式，不可为 null
     */
    ExportFormat format();

    /**
     * 把二维表编码为字节。
     *
     * <p>空表也要产出合法内容：CSV / Excel 至少写出表头，JSON 输出空 {@code rows}。</p>
     *
     * @param table 待导出的表，不可为 null
     * @return 文件字节，不可为 null
     */
    byte[] encode(ExportTable table);

    /**
     * 按基础名生成带扩展名的文件名。
     *
     * @param baseName 不含扩展名的基础名，为空时回落到 {@code export}
     * @return 如 {@code 商品列表.xlsx}
     */
    default String fileName(String baseName) {
        String name = (baseName == null || baseName.isBlank()) ? "export" : baseName.trim();
        return name + "." + format().extension();
    }
}

package com.ecommerce.data.constant;

/**
 * 异常文本常量。
 * <p>
 * 后端所有异常提示文案统一在此维护，业务代码、过滤器、全局异常处理器
 * 均通过引用本类常量获取提示信息，避免文案散落与不一致。
 * 带占位符的常量使用 {@link String#format(String, Object...)} 格式化，
 * 占位符统一为 {@code %s}。
 * </p>
 */
public final class ExceptionConstant {

    // ==================== 通用 ====================

    /**
     * 操作失败。
     */
    public static final String OPERATION_FAILED = "操作失败";

    /**
     * 数据不存在。
     */
    public static final String DATA_NOT_FOUND = "数据不存在";

    /**
     * 数据已存在。
     */
    public static final String DATA_ALREADY_EXISTS = "数据已存在";

    /**
     * 数据状态无效。
     */
    public static final String DATA_STATUS_INVALID = "数据状态无效";

    /**
     * 系统繁忙。
     */
    public static final String SYSTEM_BUSY = "系统繁忙";

    /**
     * 系统错误。
     */
    public static final String SYSTEM_ERROR = "系统错误";

    /**
     * 系统内部错误。
     */
    public static final String SYSTEM_INTERNAL_ERROR = "系统内部错误";

    // ==================== 请求参数 ====================

    /**
     * 请求参数无效。
     */
    public static final String REQUEST_PARAM_INVALID = "请求参数无效";

    /**
     * 请求体不能为空。
     */
    public static final String REQUEST_BODY_EMPTY = "请求体不能为空";

    /**
     * 请求体格式错误。
     */
    public static final String REQUEST_BODY_FORMAT_INVALID = "请求体格式错误";

    /**
     * 请求参数校验失败。
     */
    public static final String REQUEST_PARAM_VALIDATION_FAILED = "请求参数校验失败";

    /**
     * 请求媒体类型不支持。
     */
    public static final String REQUEST_MEDIA_TYPE_UNSUPPORTED = "请求媒体类型不支持";

    /**
     * 缺少请求参数，占位符为参数名称。
     */
    public static final String REQUEST_PARAM_MISSING = "缺少请求参数: %s";

    /**
     * 请求参数类型错误，占位符为参数名称。
     */
    public static final String REQUEST_PARAM_TYPE_MISMATCH = "请求参数类型错误: %s";

    /**
     * 请求方法不支持，占位符为请求方法。
     */
    public static final String REQUEST_METHOD_UNSUPPORTED = "请求方法不支持: %s";

    /**
     * 请求参数绑定失败。
     */
    public static final String REQUEST_PARAM_BIND_FAILED = "请求参数绑定失败";

    /**
     * 缺少请求头，占位符为请求头名称。
     */
    public static final String REQUEST_HEADER_MISSING = "缺少请求头: %s";

    /**
     * 缺少路径变量，占位符为变量名称。
     */
    public static final String PATH_VARIABLE_MISSING = "缺少路径变量: %s";

    /**
     * 请求路径不存在。
     */
    public static final String REQUEST_PATH_NOT_FOUND = "请求路径不存在";

    /**
     * 响应媒体类型不支持。
     */
    public static final String REQUEST_MEDIA_TYPE_NOT_ACCEPTABLE = "响应媒体类型不支持";

    /**
     * 文件上传请求解析失败。
     */
    public static final String REQUEST_MULTIPART_INVALID = "文件上传请求解析失败";

    /**
     * 上传文件大小超出限制。
     */
    public static final String UPLOAD_SIZE_EXCEEDED = "上传文件大小超出限制";

    /**
     * 日期时间格式错误。
     */
    public static final String DATE_TIME_FORMAT_INVALID = "日期时间格式错误";

    /**
     * 高德地图坐标格式无效。
     */
    public static final String AMAP_COORDINATES_INVALID = "高德地图坐标格式无效";

    /**
     * 响应数据序列化失败。
     */
    public static final String RESPONSE_DATA_WRITE_FAILED = "响应数据序列化失败";

    // ==================== 认证与授权 ====================

    /**
     * 请先登录。
     */
    public static final String UNAUTHORIZED = "请先登录";

    /**
     * 登录状态已失效。
     */
    public static final String LOGIN_STATE_INVALID = "登录状态已失效";

    /**
     * 没有权限访问该资源。
     */
    public static final String ACCESS_DENIED = "没有权限访问该资源";

    /**
     * 认证方式异常。
     */
    public static final String AUTHENTICATION_METHOD_ABNORMAL = "认证方式异常";

    /**
     * 认证方式暂未开放。
     */
    public static final String AUTHENTICATION_METHOD_UNAVAILABLE = "认证方式暂未开放";

    /**
     * 注册端不支持自助注册。
     */
    public static final String REGISTRATION_PLATFORM_UNSUPPORTED = "仅支持家长端注册，儿童账号请由家长创建";

    /**
     * 认证上下文异常。
     */
    public static final String AUTH_CONTEXT_ABNORMAL = "认证上下文异常";

    /**
     * 凭证错误。
     */
    public static final String CREDENTIALS_ERROR = "凭证错误";

    /**
     * 用户已被禁用。
     */
    public static final String USER_DISABLED = "用户已被禁用";

    /**
     * 用户ID不能为空。
     */
    public static final String USER_ID_REQUIRED = "用户ID不能为空";

    /**
     * 登录账号已存在。
     */
    public static final String USERNAME_DUPLICATED = "登录账号已存在";

    /**
     * 身份不存在。
     */
    public static final String IDENTITY_NOT_EXIST = "身份不存在";

    /**
     * 身份已被禁用。
     */
    public static final String IDENTITY_DISABLED = "身份已被禁用";

    /**
     * 当前用户不具备该身份。
     */
    public static final String IDENTITY_UNAUTHORIZED = "当前用户不具备该身份";

    /**
     * 未绑定后台角色。
     */
    public static final String BACK_OFFICE_ROLE_REQUIRED = "未绑定后台角色";

    /**
     * 两次密码输入不一致。
     */
    public static final String PASSWORD_MISMATCH = "两次密码输入不一致";

    /**
     * 用户名更新失败。
     */
    public static final String USERNAME_UPDATE_FAILED = "用户名更新失败";

    /**
     * 密码更新失败。
     */
    public static final String PASSWORD_UPDATE_FAILED = "密码更新失败";

    /**
     * 用户资料更新失败。
     */
    public static final String PROFILE_UPDATE_FAILED = "用户资料更新失败";

    /**
     * 昵称不能为空。
     */
    public static final String PROFILE_NICKNAME_REQUIRED = "昵称不能为空";

    /**
     * 一次性凭证无效或已过期。
     */
    public static final String CREDENTIAL_INVALID = "一次性凭证无效或已过期";

    /**
     * 敏感操作凭证无效或已过期。
     */
    public static final String SENSITIVE_OPERATION_CREDENTIAL_INVALID = "敏感操作验证已失效，请重新验证";

    /**
     * 手机号格式不正确。
     */
    public static final String PHONE_NUMBER_INVALID = "手机号格式不正确";

    /**
     * 手机号已注册。
     */
    public static final String PHONE_NUMBER_REGISTERED = "手机号已注册";

    /**
     * 手机号已在当前端注册。
     */
    public static final String PHONE_NUMBER_REGISTERED_ON_PLATFORM = "该手机号已在当前端注册";

    /**
     * 手机号已绑定。
     */
    public static final String PHONE_NUMBER_BOUND = "手机号已绑定";

    /**
     * 手机号尚未绑定。
     */
    public static final String PHONE_NUMBER_NOT_BOUND = "手机号尚未绑定";

    /**
     * 登录密码格式不正确。
     */
    public static final String PASSWORD_INVALID = "登录密码格式不正确";

    /**
     * 账号已被锁定。
     */
    public static final String ACCOUNT_LOCKED = "账号已被锁定，请稍后重试";

    /** 学生账号尚未建立家长绑定关系。 */
    public static final String STUDENT_PARENT_BINDING_REQUIRED = "该孩子账号尚未绑定家长，请先由家长完成绑定";

    /** 学生关联的家长账号已失效、停用或锁定。 */
    public static final String STUDENT_PARENT_UNAVAILABLE = "绑定的家长账号状态异常，请联系家长处理后重试";

    /**
     * 菜单名称不能为空。
     */
    public static final String MENU_NAME_REQUIRED = "菜单名称不能为空";

    /**
     * 菜单ID不能为空。
     */
    public static final String MENU_ID_REQUIRED = "菜单ID不能为空";

    /**
     * 菜单不存在。
     */
    public static final String MENU_NOT_FOUND = "菜单不存在";

    /**
     * 父级菜单不存在。
     */
    public static final String MENU_PARENT_NOT_FOUND = "父级菜单不存在";

    /**
     * 父级菜单不能为当前菜单自身或其下级。
     */
    public static final String MENU_PARENT_INVALID = "父级菜单不能为当前菜单自身或其下级";

    /**
     * 页面类型必须填写路由路径。
     */
    public static final String MENU_PAGE_PATH_REQUIRED = "页面类型必须填写路由路径";

    /**
     * 页面类型必须填写组件地址。
     */
    public static final String MENU_PAGE_COMPONENT_REQUIRED = "页面类型必须填写组件地址";

    /**
     * 页面不能承载子节点。
     */
    public static final String MENU_PARENT_MUST_BE_MENU = "父级只能是菜单类型，页面下不能再挂子节点";

    /**
     * 存在子节点时不能改为页面类型。
     */
    public static final String MENU_PAGE_HAS_CHILDREN = "该节点下存在子节点，不能改为页面类型";

    // ==================== 令牌 ====================

    /**
     * 访问令牌无效。
     */
    public static final String ACCESS_TOKEN_INVALID = "访问令牌无效";

    /**
     * 访问令牌已失效。
     */
    public static final String ACCESS_TOKEN_EXPIRED = "访问令牌已失效";

    /**
     * 访问令牌不能为空。
     */
    public static final String ACCESS_TOKEN_REQUIRED = "访问令牌不能为空";

    /**
     * 刷新令牌不能为空。
     */
    public static final String REFRESH_TOKEN_REQUIRED = "刷新令牌不能为空";

    /**
     * JWT 密钥不能为空。
     */
    public static final String JWT_SECRET_REQUIRED = "JWT密钥不能为空";

    /**
     * JWT 密钥长度不足。
     */
    public static final String JWT_SECRET_TOO_SHORT = "JWT密钥长度不能少于32字节";

    /**
     * JWT 密钥未配置。
     */
    public static final String JWT_SECRET_NOT_CONFIGURED = "JWT密钥未配置";

    // ==================== 请求安全 ====================

    /**
     * 禁止爬虫访问。
     */
    public static final String CRAWLER_FORBIDDEN = "禁止爬虫访问";

    /**
     * 请求不合法。
     */
    public static final String REQUEST_ILLEGAL = "请求不合法";

    /**
     * 请求时间戳不能为空。
     */
    public static final String REQUEST_TIMESTAMP_REQUIRED = "请求时间戳不能为空";

    /**
     * 请求已过期。
     */
    public static final String REQUEST_EXPIRED = "请求已过期";

    /**
     * 请求随机串不能为空。
     */
    public static final String REQUEST_NONCE_REQUIRED = "请求随机串不能为空";

    /**
     * 请勿重复提交请求。
     */
    public static final String REQUEST_DUPLICATE_SUBMIT = "请勿重复提交请求";

    /**
     * 请求来源不在白名单内。
     */
    public static final String ORIGIN_NOT_ALLOWED = "Origin is not allowed";

    // ==================== 短信与验证码 ====================

    /**
     * 手机号格式不正确。
     */
    public static final String MOBILE_FORMAT_INVALID = "手机号格式不正确";

    /**
     * 短信发送失败。
     */
    public static final String SMS_SEND_FAILED = "短信发送失败";

    /**
     * 验证码格式不正确。
     */
    public static final String SMS_CODE_FORMAT_INVALID = "验证码格式不正确";

    /**
     * 验证码校验失败。
     */
    public static final String SMS_CODE_VERIFY_FAILED = "验证码校验失败";

    /**
     * 验证码错误次数已超过限制。
     */
    public static final String SMS_CODE_ATTEMPT_LIMIT_EXCEEDED = "验证码错误次数已超过限制";

    /**
     * 验证码错误或已过期。
     */
    public static final String SMS_CODE_INVALID_OR_EXPIRED = "验证码错误或已过期";

    /**
     * 短信发送次数已超过限制。
     */
    public static final String SMS_SEND_RATE_LIMIT_EXCEEDED = "短信发送次数已超过限制";

    /**
     * 验证码长度必须大于 0。
     */
    public static final String VERIFY_CODE_LENGTH_POSITIVE = "验证码长度必须大于0";

    /**
     * 验证码类型未配置。
     */
    public static final String VERIFY_CODE_TYPE_NOT_CONFIGURED = "验证码类型未配置";

    /**
     * 验证码类型取值非法。
     */
    public static final String VERIFY_CODE_TYPE_INVALID = "验证码类型必须为 NUMBER、LETTER 或 MIX";

    // ==================== 富文本与媒资 ====================

    /**
     * 富文本内容过长。
     */
    public static final String RICH_TEXT_CONTENT_TOO_LONG = "富文本内容过长";

    /**
     * 富文本图片数量超过限制。
     */
    public static final String RICH_TEXT_IMAGE_COUNT_EXCEEDED = "富文本图片数量超过限制";

    /**
     * 富文本中的图片媒资无效。
     */
    public static final String RICH_TEXT_IMAGE_MEDIA_INVALID = "富文本中的图片媒资无效";

    /**
     * 富文本图片必须引用已上传的媒资。
     */
    public static final String RICH_TEXT_IMAGE_MEDIA_REQUIRED = "富文本图片必须引用已上传的媒资";

    // ==================== 枚举与类型转换 ====================

    /**
     * SSE 事件类型异常。
     */
    public static final String SSE_EVENT_TYPE_INVALID = "SSE事件类型异常";

    /**
     * 角色编码异常。
     */
    public static final String ROLE_CODE_INVALID = "角色编码异常";

    // ==================== 角色维护 ====================

    /**
     * 角色ID不能为空。
     */
    public static final String ROLE_ID_REQUIRED = "角色ID不能为空";

    /**
     * 角色编码不能为空。
     */
    public static final String ROLE_CODE_REQUIRED = "角色编码不能为空";

    /**
     * 角色名称不能为空。
     */
    public static final String ROLE_NAME_REQUIRED = "角色名称不能为空";

    /**
     * 角色归属端不能为空。
     */
    public static final String ROLE_SCOPE_REQUIRED = "角色归属端不能为空";

    /**
     * 角色不存在。
     */
    public static final String ROLE_NOT_FOUND = "角色不存在";

    /**
     * 角色编码已存在。
     */
    public static final String ROLE_CODE_DUPLICATED = "角色编码已存在";

    /**
     * 角色编码与系统内置角色冲突。
     */
    public static final String ROLE_CODE_RESERVED = "角色编码与系统内置角色冲突";

    /**
     * 系统内置角色不允许删除。
     */
    public static final String ROLE_BUILT_IN_PROTECTED = "系统内置角色不允许删除";

    /**
     * 超级管理员角色的基础信息与启停状态不允许修改。
     *
     * <p>超级管理员只保留菜单授权能力：基础信息、启停、删除、权限点均固定，
     * 避免出现无权限点却持有菜单的不可用状态。</p>
     */
    public static final String ROLE_SUPER_ADMIN_READONLY = "超级管理员角色的基础信息与状态不允许修改";

    /**
     * 超级管理员角色的权限不允许调整。
     */
    public static final String ROLE_SUPER_ADMIN_PROTECTED = "超级管理员角色的权限不允许调整";

    /**
     * 无法转换为数字，占位符为原始值。
     */
    public static final String NUMBER_CONVERT_FAILED = "无法转换为数字: %s";

    /**
     * 不支持的数字类型，占位符为类型描述。
     */
    public static final String NUMBER_TYPE_UNSUPPORTED = "不支持的数字类型: %s";

    /**
     * 无法转换为布尔值，占位符为原始值。
     */
    public static final String BOOLEAN_CONVERT_FAILED = "无法转换为Boolean: %s";

    /**
     * 无法转换为枚举，占位符为原始值。
     */
    public static final String ENUM_CONVERT_FAILED = "无法转换为枚举: %s";

    // ==================== 编号与序列化 ====================

    /**
     * 编号长度非法，占位符为实际长度。
     */
    public static final String CODE_NO_LENGTH_INVALID = "编号长度必须为20位，实际长度：%s";

    /**
     * 业务前缀不能为空。
     */
    public static final String CODE_NO_PREFIX_REQUIRED = "业务前缀不能为空";

    /**
     * 业务前缀长度非法。
     */
    public static final String CODE_NO_PREFIX_LENGTH_INVALID = "业务前缀长度必须为3位";

    /**
     * 雪花 ID 编码长度超出限制，占位符为实际长度。
     */
    public static final String CODE_NO_SNOWFLAKE_LENGTH_EXCEEDED = "雪花ID编码长度超出限制，实际长度：%s";

    /**
     * 生成编号摘要失败。
     */
    public static final String CODE_NO_DIGEST_GENERATE_FAILED = "生成编号摘要失败";

    /**
     * JSON 序列化失败。
     */
    public static final String JSON_SERIALIZE_FAILED = "JSON序列化失败";

    /**
     * JSON 反序列化失败。
     */
    public static final String JSON_DESERIALIZE_FAILED = "JSON反序列化失败";

    /**
     * JSON 反序列化失败，占位符为原始异常信息。
     */
    public static final String JSON_DESERIALIZE_FAILED_WITH_CAUSE = "JSON反序列化失败: %s";

    /**
     * 响应对象属性缺失，占位符依次为目标类型与属性名。
     */
    public static final String RESPONSE_SOURCE_PROPERTY_MISSING = "Missing response source property: %s.%s";

    // ==================== HTTP 工具 ====================

    /**
     * HttpServletRequest 对象为空。
     */
    public static final String HTTP_REQUEST_REQUIRED = "HttpServletRequest对象为空";

    /**
     * HttpServletResponse 对象为空。
     */
    public static final String HTTP_RESPONSE_REQUIRED = "HttpServletResponse对象为空";

    /**
     * 写入响应失败。
     */
    public static final String HTTP_RESPONSE_WRITE_FAILED = "写入响应失败";

    // ==================== 加密与密钥 ====================

    /**
     * RSA 私钥配置路径为空。
     */
    public static final String CRYPTO_RSA_PRIVATE_PATH_BLANK = "RSA私钥配置 application.crypto.rsa-private-path 不能为空";

    /**
     * RSA 公钥配置路径为空。
     */
    public static final String CRYPTO_RSA_PUBLIC_PATH_BLANK = "RSA公钥配置 application.crypto.rsa-public-path 不能为空";

    /**
     * RSA 密钥文件不存在，占位符为密钥路径。
     */
    public static final String CRYPTO_KEY_FILE_NOT_FOUND = "RSA密钥文件不存在: %s";

    /**
     * RSA 密钥文件读取失败，占位符为密钥路径。
     */
    public static final String CRYPTO_KEY_FILE_READ_FAILED = "RSA密钥文件读取失败: %s";

    /**
     * RSA 密钥内容为空，占位符为密钥路径。
     */
    public static final String CRYPTO_KEY_CONTENT_BLANK = "RSA密钥内容为空: %s";

    /**
     * RSA 密钥 PEM 起始标识不正确，占位符依次为密钥路径与期望的起始标识。
     */
    public static final String CRYPTO_KEY_PEM_HEADER_INVALID = "RSA密钥PEM格式不正确，期望起始标识 %2$s，密钥来源: %1$s";

    /**
     * RSA 密钥使用了不支持的 PKCS#1 格式，占位符为密钥路径。
     */
    public static final String CRYPTO_KEY_FORMAT_UNSUPPORTED = "RSA密钥格式不支持PKCS#1，请转换为PKCS#8/X.509格式: %s";

    /**
     * RSA 密钥 Base64 内容解码失败，占位符为密钥路径。
     */
    public static final String CRYPTO_KEY_BASE64_INVALID = "RSA密钥Base64内容解码失败: %s";

    /**
     * RSA 私钥解析失败，占位符为密钥路径。
     */
    public static final String CRYPTO_RSA_PRIVATE_KEY_INVALID = "RSA私钥解析失败，请确认密钥为PKCS#8格式: %s";

    /**
     * RSA 公钥解析失败，占位符为密钥路径。
     */
    public static final String CRYPTO_RSA_PUBLIC_KEY_INVALID = "RSA公钥解析失败，请确认密钥为X.509格式: %s";

    /**
     * RSA 公私钥不匹配。
     */
    public static final String CRYPTO_RSA_KEY_PAIR_MISMATCH = "RSA公私钥不匹配，请检查 application.crypto 配置";

    // ==================== 数据库 ====================

    /**
     * 数据库访问失败。
     */
    public static final String DATABASE_ACCESS_FAILED = "数据库访问失败";

    /**
     * 数据库操作失败。
     */
    public static final String DATABASE_OPERATION_FAILED = "数据库操作失败";

    /**
     * 数据库连接失败。
     */
    public static final String DATABASE_CONNECTION_FAILED = "数据库连接失败";

    /**
     * 数据库资源不可用。
     */
    public static final String DATABASE_RESOURCE_UNAVAILABLE = "数据库资源不可用";

    /**
     * SQL 语句错误。
     */
    public static final String DATABASE_SQL_GRAMMAR_ERROR = "SQL语句错误";

    /**
     * 数据库操作超时。
     */
    public static final String DATABASE_OPERATION_TIMEOUT = "数据库操作超时";

    /**
     * 数据并发修改冲突。
     */
    public static final String DATABASE_CONCURRENCY_CONFLICT = "数据并发修改冲突，请重试";

    /**
     * 数据完整性约束校验失败。
     */
    public static final String DATABASE_INTEGRITY_VIOLATION = "数据完整性约束校验失败";

    /**
     * 数据查询结果数量异常。
     */
    public static final String DATABASE_RESULT_SIZE_INVALID = "数据查询结果数量异常";

    /**
     * 数据查询结果不唯一。
     */
    public static final String DATABASE_RESULT_NOT_UNIQUE = "数据查询结果不唯一";

    /**
     * 数据库事务处理失败。
     */
    public static final String DATABASE_TRANSACTION_FAILED = "数据库事务处理失败";

    // ==================== 并发与超时 ====================

    /**
     * 请求处理超时。
     */
    public static final String REQUEST_PROCESSING_TIMEOUT = "请求处理超时，请稍后重试";

    // ==================== 客户端 ====================

    /**
     * 客户端已断开连接。
     */
    public static final String CLIENT_DISCONNECTED = "客户端已断开连接";

    // ==================== 设备管控 ====================

    /**
     * 设备绑定记录不存在。
     */
    public static final String DEVICE_BIND_NOT_FOUND = "设备绑定记录不存在";

    /**
     * 设备未处于已绑定状态。
     */
    public static final String DEVICE_BIND_NOT_ACTIVE = "设备未处于已绑定状态，无法下发管控指令";

    /**
     * 无权操作该设备。
     */
    public static final String DEVICE_BIND_ACCESS_DENIED = "无权操作该设备";

    /**
     * 设备已被其他学生账号绑定。
     */
    public static final String DEVICE_BIND_OCCUPIED = "该设备已被其他账号绑定";

    /**
     * 设备平台不适用该管控指令，占位符为指令名称。
     */
    public static final String DEVICE_COMMAND_PLATFORM_UNSUPPORTED = "当前设备平台不适用该管控指令：%s";

    /**
     * 管控指令不存在，占位符为指令ID。
     */
    public static final String DEVICE_COMMAND_NOT_FOUND = "管控指令不存在：%s";

    /**
     * 指令已结束，不接受重复回执。
     */
    public static final String DEVICE_COMMAND_ALREADY_FINAL = "指令已结束，不接受重复回执";

    /**
     * 管控能力编码无效，占位符为能力编码。
     */
    public static final String DEVICE_ACTION_INVALID = "未定义的管控能力：%s";

    /**
     * 应用清单为空。
     */
    public static final String DEVICE_APP_LIST_EMPTY = "应用清单不能为空";

    // ==================== 采集 ====================

    /**
     * 站点要求人机校验且等待超时，占位说明需要真人介入。
     *
     * <p>文案里点明「在浏览器窗口中完成」：被接管的浏览器就在客户机器上，
     * 让他去别处找是白费时间。</p>
     */
    public static final String HUMAN_CHALLENGE_REQUIRED =
            "站点要求人机校验，请在浏览器窗口中完成验证后重试，或调大 humanWaitSeconds";

    /**
     * 站点登录态失效，需在被接管的浏览器里重新登录。
     */
    public static final String SITE_LOGIN_REQUIRED =
            "站点登录态已失效，请在浏览器窗口中重新登录后重试";

    /**
     * 浏览器不可用：连不上 CDP 端点。
     *
     * <p>文案直接把「怎么起浏览器」写在里面。单机版这个错的占比最高，
     * 让客户自己去猜「系统内部错误」是什么意思，成本远高于多写这几十个字。</p>
     */
    public static final String BROWSER_UNAVAILABLE =
            "浏览器不可用：请先启动带调试端口的浏览器（chrome.exe --remote-debugging-port=9222 "
                    + "--user-data-dir=\"C:\\chrome-cdp-profile\"），并确认 playwright.static.config.cdp.endpoint 配置正确";

    /**
     * 私有构造方法，防止实例化。
     */
    private ExceptionConstant() {
    }
    /** 家长未获授权或授权已被撤销。 */
    public static final String DEVICE_CONTROL_PERMISSION_DENIED = "当前家长未获该设备控制权限";
    /** 控制权限只可分配给家长端角色。 */
    public static final String DEVICE_CONTROL_ROLE_INVALID = "请选择家长端角色，且控制权限必须存在";
    /** 用户角色分配必须属于相同端且处于启用状态。 */
    public static final String ROLE_ASSIGNMENT_SCOPE_INVALID = "用户或角色不存在、角色已禁用或归属端不一致";
    /** 指令定义校验错误。 */
    public static final String DEVICE_DEFINITION_INVALID = "指令配置或参数不符合协议规则";
    /** 编码唯一性与不可变性约束。 */
    public static final String DEVICE_DEFINITION_CONFLICT = "指令编码已存在、配置已变更或编码被修改，请刷新后重试";
    /** 权限图标必须引用有效图片媒资。 */
    public static final String DEVICE_DEFINITION_ICON_INVALID = "图标媒资不存在或不是图片，请重新上传";
    /** 已停用的定义不得下发。 */
    public static final String DEVICE_DEFINITION_DISABLED = "指令未配置或已停用";
}

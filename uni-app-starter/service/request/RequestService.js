/** 默认请求超时时间，单位毫秒。 */
const DEFAULT_TIMEOUT = 10000

/**
 * uni-app HTTP 请求服务（uni.request 纯二次封装）。
 * <p>只做两件事：合并配置（实例配置 + 方法配置）、调度 uni.request 并原样返回响应。</p>
 * <p>配置分两层：实例配置（create 时给定）与方法配置（每次调用的 options），方法配置优先。</p>
 * <p>headers 支持传函数，每次请求前求值（可异步），用于动态生成 token 等请求头。</p>
 * <p>不解析业务码、不替换响应体，这些全部交给调用方处理。</p>
 */
export class RequestService {
  /**
   * @param {Object} [options] 实例默认配置。
   * @param {String} [options.baseUrl] 接口基础地址。
   * @param {Number} [options.timeout=10000] 请求超时时间，单位毫秒。
   * @param {Object|Function} [options.headers] 默认请求头；可为函数，每次请求时求值（支持异步）。
   * @param {Boolean} [options.logEnabled=false] 是否记录请求/响应日志。
   */
  constructor(options = {}) {
    requireObject(options, 'options', '请求配置')
    this.defaults = {
      timeout: DEFAULT_TIMEOUT,
      logEnabled: false,
      ...options,
      headers: typeof options.headers === 'function' ? options.headers : { ...(options.headers || {}) }
    }
  }

  /**
   * 派生一个全新实例（拥有独立 defaults，互不干扰）。
   *
   * @param {Object} [options] 新实例配置（baseUrl / timeout / headers 等）。
   * @returns {RequestService} 新实例。
   */
  create(options = {}) {
    return new RequestService(options)
  }

  /**
   * 发起 GET 请求。
   *
   * @param {String} url 请求路径或完整地址。
   * @param {Object} [data] 查询参数。
   * @param {Object} [options] 本次请求配置，覆盖实例配置。
   * @returns {Promise<Object>} uni.request 响应。
   */
  get(url, data = undefined, options = {}) {
    return this.request({ ...options, url, data, method: 'GET' })
  }

  /**
   * 发起 POST 请求。
   *
   * @param {String} url 请求路径或完整地址。
   * @param {*} [data] 请求体。
   * @param {Object} [options] 本次请求配置，覆盖实例配置。
   * @returns {Promise<Object>} uni.request 响应。
   */
  post(url, data = undefined, options = {}) {
    return this.request({ ...options, url, data, method: 'POST' })
  }

  /**
   * 发起 PUT 请求。
   *
   * @param {String} url 请求路径或完整地址。
   * @param {*} [data] 请求体。
   * @param {Object} [options] 本次请求配置，覆盖实例配置。
   * @returns {Promise<Object>} uni.request 响应。
   */
  put(url, data = undefined, options = {}) {
    return this.request({ ...options, url, data, method: 'PUT' })
  }

  /**
   * 发起 DELETE 请求。
   *
   * @param {String} url 请求路径或完整地址。
   * @param {*} [data] 请求参数。
   * @param {Object} [options] 本次请求配置，覆盖实例配置。
   * @returns {Promise<Object>} uni.request 响应。
   */
  delete(url, data = undefined, options = {}) {
    return this.request({ ...options, url, data, method: 'DELETE' })
  }

  /**
   * 发起 HTTP 请求：合并配置 → 调度 uni.request → 原样返回响应。
   *
   * @param {Object} config 请求配置，必须包含 url。
   * @returns {Promise<Object>} uni.request 响应。
   */
  async request(config = {}) {
    requireObject(config, 'config', '请求配置')
    requireText(config.url, 'url', '请求配置')
    const mergedConfig = await this.mergeConfig(config)
    return this.dispatchRequest(mergedConfig)
  }

  /**
   * 真正调用 uni.request 的调度方法。
   *
   * @param {Object} config 已合并配置。
   * @returns {Promise<Object>} uni.request 响应。
   */
  dispatchRequest(config) {
    if (typeof uni === 'undefined' || typeof uni.request !== 'function') {
      return Promise.reject(new Error('当前运行环境不支持 uni.request'))
    }
    const { logEnabled, headers, header, ...requestOptions } = config
    this.logRequest(config, logEnabled)
    return new Promise((resolve, reject) => {
      uni.request({
        ...requestOptions,
        header: headers,
        success: (response) => {
          this.logResponse(response, logEnabled)
          resolve(response)
        },
        fail: (error) => {
          this.logResponse(undefined, logEnabled, error)
          reject(error)
        }
      })
    })
  }

  /**
   * 合并实例默认配置与本次请求配置（方法配置优先，headers 两层合并）。
   * headers 支持函数：每次请求前求值，可同步可异步，函数接收本次请求配置。
   *
   * @param {Object} config 本次请求配置。
   * @returns {Promise<Object>} 合并后的请求配置。
   */
  async mergeConfig(config) {
    const defaults = this.defaults || {}
    const timeout = config.timeout ?? defaults.timeout ?? DEFAULT_TIMEOUT
    const baseUrl = config.baseUrl ?? defaults.baseUrl ?? ''
    const url = /^(https?|wss?):\/\//i.test(config.url) ? config.url : joinPath(baseUrl, config.url)
    const method = (config.method || defaults.method || 'GET').toUpperCase()
    const context = { ...defaults, ...config, url, method, timeout }
    const defaultHeaders = await resolveHeaders(defaults.headers, context)
    const requestHeaders = await resolveHeaders(config.headers, context)
    return {
      ...defaults,
      ...config,
      url,
      method,
      timeout,
      logEnabled: config.logEnabled ?? defaults.logEnabled ?? false,
      headers: {
        ...defaultHeaders,
        ...(defaults.header || {}),
        ...requestHeaders,
        ...(config.header || {})
      }
    }
  }

  /**
   * 记录请求日志：请求路径、请求头、请求体。
   *
   * @param {Object} config 已合并请求配置。
   * @param {Boolean} [enabled] 本次请求是否启用日志。
   */
  logRequest(config, enabled = false) {
    if (!enabled || typeof console === 'undefined') {
      return
    }
    console.info('[Request]', {
      url: config.url,
      header: config.headers,
      body: config.data
    })
  }

  /**
   * 记录响应日志：响应状态码、错误信息、响应体。
   *
   * @param {Object} [response] uni.request 响应，网络失败时为 undefined。
   * @param {Boolean} [enabled] 本次请求是否启用日志。
   * @param {Error} [error] 异常对象，业务失败或网络失败时传入。
   */
  logResponse(response = undefined, enabled = false, error = undefined) {
    if (!enabled || typeof console === 'undefined') {
      return
    }
    const logMethod = error ? console.warn : console.info
    logMethod('[Response]', {
      statusCode: response?.statusCode,
      error: error?.message ?? error?.errMsg,
      body: response?.data
    })
  }
}


/**
 * 求值请求头：对象原样返回，函数则调用（支持异步），结果非对象时按空对象处理。
 *
 * @param {Object|Function|undefined} headers 请求头配置。
 * @param {Object} context 本次请求上下文，作为函数参数传入。
 * @returns {Promise<Object>} 求值后的请求头对象。
 */
async function resolveHeaders(headers, context) {
  if (typeof headers === 'function') {
    const resolved = await headers(context)
    return resolved && typeof resolved === 'object' && !Array.isArray(resolved) ? resolved : {}
  }
  return headers || {}
}

/**
 * 拼接两个 URL 或路径片段，自动处理中间斜杠。
 *
 * @param {String} first 第一个片段。
 * @param {String} second 第二个片段。
 * @returns {String} 拼接后的 URL 或路径。
 */
function joinPath(first, second) {
  const left = typeof first === 'string' ? first.replace(/\/+$/, '') : ''
  const right = typeof second === 'string' ? second.replace(/^\/+/, '') : ''
  if (!left) {
    return second || ''
  }
  if (!right) {
    return left
  }
  return `${left}/${right}`
}
/**
 * 校验值是否为对象（排除 null 与数组）。
 *
 * @param {*} value 待校验值。
 * @param {String} name 参数名称。
 * @param {String} [label='参数'] 参数类别前缀。
 */
function requireObject(value, name, label = '参数') {
  if (value === null || typeof value !== 'object' || Array.isArray(value)) {
    throw new Error(`${label}必须为对象: ${name}`)
  }
}

/**
 * 校验值是否为非空字符串。
 *
 * @param {*} value 待校验值。
 * @param {String} name 参数名称。
 * @param {String} [label='参数'] 参数类别前缀。
 */
function requireText(value, name, label = '参数') {
  if (typeof value !== 'string' || value.trim().length === 0) {
    throw new Error(`${label}不能为空: ${name}`)
  }
}


/** 默认请求实例（可直接使用）。 */
const request = new RequestService()

/* 对外仅暴露 create / request / get / post / put / delete 六个方法。 */
RequestService.create = (options) => request.create(options)
RequestService.request = (config) => request.request(config)
RequestService.get = (url, data, options) => request.get(url, data, options)
RequestService.post = (url, data, options) => request.post(url, data, options)
RequestService.put = (url, data, options) => request.put(url, data, options)
RequestService.delete = (url, data, options) => request.delete(url, data, options)

export default request

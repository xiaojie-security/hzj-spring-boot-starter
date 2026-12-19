/**
 * 统一缓存注入服务。
 *
 * <p>底层只封装 uni 的 Storage 同步 API（setStorageSync / getStorageSync /
 * removeStorageSync / clearStorageSync），对外提供一组手动 set/get 方法。
 * 所有Store通过本服务注入缓存，不再依赖 pinia 及其持久化插件。</p>
 *
 * <p>读写统一做 JSON 序列化：写入时 JSON.stringify，读取时尝试 JSON.parse，
 * 解析失败则按原始字符串返回，兼容历史明文存储的数据。</p>
 */

/** 序列化后写入本地存储。 */
const writeStorage = (key, value) => {
  try {
    uni.setStorageSync(key, JSON.stringify(value))
  } catch (error) {
    console.error('[StoreService] setStorageSync failed', key, error)
  }
}

/** 读取并反序列化本地存储；缺失返回 undefined，解析失败按原始字符串处理。 */
const readStorage = (key) => {
  try {
    const value = uni.getStorageSync(key)
    if (value === undefined || value === null || value === '') {
      return undefined
    }
    if (typeof value !== 'string') {
      return value
    }
    try {
      return JSON.parse(value)
    } catch (error) {
      return value
    }
  } catch (error) {
    console.error('[StoreService] getStorageSync failed', key, error)
    return undefined
  }
}

/** 删除单个存储键。 */
const dropStorage = (key) => {
  try {
    uni.removeStorageSync(key)
  } catch (error) {
    console.error('[StoreService] removeStorageSync failed', key, error)
  }
}

/** 清空全部本地存储。 */
const dropAllStorage = () => {
  try {
    uni.clearStorageSync()
  } catch (error) {
    console.error('[StoreService] clearStorageSync failed', error)
  }
}

export const StoreService = Object.freeze({
  /**
   * 读取缓存值。
   *
   * @param {String} key 存储键。
   * @param {*} [defaultValue] 缺失时的默认值。
   * @returns {*} 缓存值或默认值。
   */
  get(key, defaultValue = undefined) {
    const value = readStorage(key)
    return value === undefined ? defaultValue : value
  },

  /**
   * 写入缓存值。
   *
   * @param {String} key 存储键。
   * @param {*} value 任意可序列化值。
   */
  set(key, value) {
    writeStorage(key, value)
  },

  /**
   * 删除缓存值。
   *
   * @param {String} key 存储键。
   */
  remove(key) {
    dropStorage(key)
  },

  /**
   * 清空全部缓存（谨慎使用，会影响其它模块数据）。
   */
  clear() {
    dropAllStorage()
  }
})

export default StoreService

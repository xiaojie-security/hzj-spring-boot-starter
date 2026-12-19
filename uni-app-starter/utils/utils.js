/**
 * 通用数字格式化（支持数字/字符串数字，用于销量、点击、浏览、收藏）
 * @param {number|string|null|undefined} num 原始数值
 * @returns {string} 格式化展示文本
 */
export function formatNumberShow(num) {
    const n = Number(num);
    // 无效数字、负数、0 返回 '0'
    if (isNaN(n) || n <= 0) {
        return '0';
    }

    if (n <= 999) {
        return String(n);
    } else if (n < 10000) {
        return '999+';
    } else if (n < 100000) {
        return '10w';
    } else {
        return '10w+';
    }
}

/**
 * 生成 UUID。
 *
 * @param {Boolean} [joined=true] 是否按 8-4-4-4-12 分段拼接；false 时返回 32 位连续字符串。
 * @param {String} [separator='-'] 拼接字符，仅 joined 为 true 时生效。
 * @returns {String} UUID 字符串。
 */
export function uuid(joined = true, separator = '-') {
    let id
    if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
        id = crypto.randomUUID()
    } else if (typeof crypto !== 'undefined' && typeof crypto.getRandomValues === 'function') {
        const values = crypto.getRandomValues(new Uint8Array(16))
        values[6] = (values[6] & 0x0f) | 0x40
        values[8] = (values[8] & 0x3f) | 0x80
        const hexadecimalValues = Array.from(values, (value) => value.toString(16).padStart(2, '0'))
        id = `${hexadecimalValues.slice(0, 4).join('')}-${hexadecimalValues.slice(4, 6).join('')}-${hexadecimalValues.slice(6, 8).join('')}-${hexadecimalValues.slice(8, 10).join('')}-${hexadecimalValues.slice(10, 16).join('')}`
    } else {
        id = 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (character) => {
            const randomValue = Math.floor(Math.random() * 16)
            const value = character === 'x' ? randomValue : (randomValue & 0x03) | 0x08
            return value.toString(16)
        })
    }
    if (!joined) {
        return id.replace(/-/g, '')
    }
    return separator === '-' ? id : id.replace(/-/g, separator)
}


/**
 * 判断值是否为非空字符串。
 *
 * @param {*} value 待判断值。
 * @returns {Boolean} 是否为非空字符串。
 */
export function isText(value) {
    return typeof value === 'string' && value.trim().length > 0
}

/**
 * 校验值是否为对象（排除 null 与数组）。
 *
 * @param {*} value 待校验值。
 * @param {String} name 参数名称。
 * @param {String} [label='参数'] 参数类别前缀。
 */
export function requireObject(value, name, label = '参数') {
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
export function requireText(value, name, label = '参数') {
    if (typeof value !== 'string' || value.trim().length === 0) {
        throw new Error(`${label}不能为空: ${name}`)
    }
}




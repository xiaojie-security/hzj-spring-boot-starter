import { getUploadSignature, queryFile } from '@/api/file/fileApi.js'
import { uuid } from '@/utils/utils.js'

/** OSS 客户端直传常量。 */
const UploadConstant = Object.freeze({
  DEFAULT_FIELD_NAME: 'file',
  DEFAULT_POLL_INTERVAL: 1000,
  DEFAULT_POLL_RETRIES: 20
})

/** 文件上传固定提示文案。 */
const UploadMessage = Object.freeze({
  DEFAULT_LOADING: '文件上传中...',
  REQUEST_FAILED: '请求失败',
  FILE_PATH_REQUIRED: '未获取到可上传的文件路径',
  SIGNATURE_EMPTY: '获取 OSS 上传策略失败，返回数据为空',
  SIGNATURE_INCOMPLETE: '获取 OSS 上传签名失败，返回数据不完整',
  UPLOAD_CALLBACK_TIMEOUT: '文件已上传，但媒资回调超时，请检查 OSS 回调配置',
  UPLOAD_FAILED: '文件上传失败'
})

/**
 * 解析 uni-app 文件输入中的本地路径。
 *
 * @param {*} file 文件路径或 uni.choose* 返回的文件对象。
 * @returns {String} 本地文件路径。
 */
function resolveUploadFilePath(file) {
  if (typeof file === 'string') {
    return file.trim()
  }
  if (!file || typeof file !== 'object') {
    return ''
  }
  return String(file.tempFilePath || file.filePath || file.path || file.url || '').trim()
}

/**
 * 从文件输入中获取原始文件名。
 *
 * @param {*} file 文件路径或文件对象。
 * @returns {String} 原始文件名。
 */
function resolveOriginalFileName(file) {
  const explicitName = typeof file?.name === 'string' ? file.name.trim() : ''
  if (explicitName) {
    return explicitName
  }
  const filePath = resolveUploadFilePath(file).split(/[?#]/, 1)[0]
  const pathSegments = filePath.split(/[\\/]/).filter(Boolean)
  if (pathSegments.length === 0) {
    throw new Error(UploadMessage.FILE_PATH_REQUIRED)
  }
  try {
    return decodeURIComponent(pathSegments[pathSegments.length - 1]) || 'upload-file'
  } catch (error) {
    return pathSegments[pathSegments.length - 1] || 'upload-file'
  }
}

/**
 * 基于原始文件名生成新的对象名称。
 *
 * @param {String} originalName 原始文件名。
 * @returns {String} 新文件名。
 */
function createUploadFileName(originalName) {
  const dotIndex = originalName.lastIndexOf('.')
  const extension = dotIndex > 0 && dotIndex < originalName.length - 1
    ? originalName.slice(dotIndex + 1)
    : ''
  const id = uuid()
  return extension ? `${id}.${extension}` : id
}

/**
 * 拼接 OSS 对象 key。
 *
 * @param {String} directory OSS 目录前缀。
 * @param {String} fileName 新文件名。
 * @returns {String} OSS 对象 key。
 */
function buildObjectKey(directory, fileName) {
  const prefix = String(directory || '').trim()
  if (!prefix) {
    return fileName
  }
  return prefix.endsWith('/') ? `${prefix}${fileName}` : `${prefix}/${fileName}`
}

/**
 * 兼容后端签名对象的字段命名，生成 OSS 表单参数。
 *
 * @param {Object} signature OSS 直传签名。
 * @param {String} objectKey OSS 对象 key。
 * @param {String} originalName 原始文件名。
 * @param {String} fileName 新文件名。
 * @returns {Object} uni.uploadFile formData 参数。
 */
function buildOssFormData(signature, objectKey, originalName, fileName) {
  return {
    success_action_status: '200',
    key: objectKey,
    policy: signature.policy,
    'x-oss-signature': signature.signature,
    'x-oss-signature-version': signature.version,
    'x-oss-credential': signature.x_oss_credential ?? signature.xOssCredential,
    'x-oss-date': signature.x_oss_date ?? signature.xOssDate,
    'x-oss-security-token': signature.security_token ?? signature.securityToken,
    callback: signature.callback,
    'x:oss_id': String(signature.ossId),
    'x:original_name': originalName,
    'x:file_name': fileName
  }
}

/**
 * 将本地文件通过 uni-app 上传接口直传到 OSS。
 *
 * @param {Object} options OSS 直传参数。
 * @returns {Promise<Object>} uni.uploadFile 成功响应。
 */
function dispatchOssUpload(options) {
  return new Promise((resolve, reject) => {
    if (typeof uni === 'undefined' || typeof uni.uploadFile !== 'function') {
      reject(new Error('当前运行环境不支持 uni.uploadFile'))
      return
    }
    uni.uploadFile({
      fileName: options.fileName,
      filePath: options.filePath,
      formData: options.formData,
      name: options.fieldName,
      url: options.host,
      success: (response) => {
        const statusCode = Number(response?.statusCode || 0)
        if (statusCode >= 200 && statusCode < 300) {
          resolve(response)
          return
        }
        const error = new Error(`${UploadMessage.UPLOAD_FAILED}，状态码 ${statusCode || '未知'}`)
        error.response = response
        reject(error)
      },
      fail: (error) => reject(new Error(error?.errMsg || UploadMessage.UPLOAD_FAILED))
    })
  })
}

/**
 * 将服务端返回值解析为直传策略。
 *
 * @param {Object} response UploadVo 或直接签名对象。
 * @param {String} originalName 原始文件名。
 * @param {String} fileName 新文件名。
 * @returns {Object} 直传所需的 host、媒资 ID 和表单参数。
 */
function resolveSignature(response, originalName, fileName) {
  const signature = response?.signature && typeof response.signature === 'object'
    ? response.signature
    : response
  if (!signature || typeof signature !== 'object' || Array.isArray(signature)) {
    throw new Error(UploadMessage.SIGNATURE_EMPTY)
  }
  const host = String(signature?.host || '').trim()
  const ossId = String(signature?.ossId || '').trim()
  const objectKey = buildObjectKey(signature?.dir, fileName)
  const formData = buildOssFormData(signature || {}, objectKey, originalName, fileName)
  const requiredFields = [
    host,
    ossId,
    signature?.policy,
    signature?.signature,
    signature?.x_oss_credential ?? signature?.xOssCredential,
    signature?.x_oss_date ?? signature?.xOssDate,
    signature?.security_token ?? signature?.securityToken,
    signature?.callback
  ]
  if (requiredFields.some((value) => value === undefined || value === null || String(value).trim() === '')) {
    throw new Error(UploadMessage.SIGNATURE_INCOMPLETE)
  }
  return { fileName, formData, host, ossId, originalName }
}

/**
 * 等待 OSS 回调写入媒资表，每次轮询间隔相比上一次递增。
 *
 * @param {String} ossId OSS 文件 ID。
 * @param {Object} [options] 轮询配置。
 * @param {Number} [options.baseInterval=1000] 初始轮询间隔，单位毫秒。
 * @param {Number} [options.increment=500] 每次轮询递增间隔，单位毫秒。
 * @param {Number} [options.retries=20] 最大轮询次数。
 * @returns {Promise<Object>} FileInfoVo 文件信息。
 */
async function waitForUploadReady(ossId, options = {}) {
  const baseInterval = options.baseInterval ?? UploadConstant.DEFAULT_POLL_INTERVAL
  const increment = options.increment ?? 500
  const retries = options.retries ?? UploadConstant.DEFAULT_POLL_RETRIES
  let currentInterval = baseInterval

  for (let attempt = 0; attempt < retries; attempt += 1) {
    try {
      const fileInfo = await queryFile({ ossId })
      if (fileInfo?.ossId) {
        return fileInfo
      }
    } catch (error) {
      if (attempt === retries - 1) {
        throw error
      }
    }

    await new Promise((resolve) => setTimeout(resolve, currentInterval))
    currentInterval += increment
  }
  throw new Error(UploadMessage.UPLOAD_CALLBACK_TIMEOUT)
}

/**
 * 使用 OSS 客户端直传文件并等待媒资回调完成。
 *
 * @param {*} file 文件路径或 uni-app 文件对象。
 * @param {Object} [options] 直传配置。
 * @param {String} [options.fieldName=file] OSS 文件字段名。
 * @param {Boolean} [options.showLoading=true] 是否显示上传 loading。
 * @param {String} [options.loadingText=文件上传中...] loading 文案。
 * @param {Boolean} [options.waitForReady=true] 是否等待后端媒资记录可查询。
 * @param {Number} [options.pollBaseInterval=1000] 媒资轮询初始间隔，单位毫秒。
 * @param {Number} [options.pollIncrement=500] 媒资轮询递增间隔，单位毫秒。
 * @param {Number} [options.pollRetries=20] 媒资最大轮询次数。
 * @returns {Promise<Object>} 上传结果，包含 ossId、url、originalName、fileName、contentType。
 */
export const uploadFileBySignature = async (file, options = {}) => {
  const {
    fieldName = UploadConstant.DEFAULT_FIELD_NAME,
    loadingText = UploadMessage.DEFAULT_LOADING,
    pollBaseInterval = UploadConstant.DEFAULT_POLL_INTERVAL,
    pollIncrement = 500,
    pollRetries = UploadConstant.DEFAULT_POLL_RETRIES,
    showLoading = true,
    waitForReady = true
  } = options
  const filePath = resolveUploadFilePath(file)
  if (!filePath) {
    throw new Error(UploadMessage.FILE_PATH_REQUIRED)
  }
  const originalName = resolveOriginalFileName(file)
  const fileName = createUploadFileName(originalName)

  if (showLoading && typeof uni !== 'undefined' && typeof uni.showLoading === 'function') {
    uni.showLoading({ mask: true, title: loadingText })
  }
  try {
    const signatureResponse = await getUploadSignature()
    const signature = resolveSignature(signatureResponse, originalName, fileName)
    await dispatchOssUpload({
      fieldName,
      fileName: signature.fileName,
      filePath,
      formData: signature.formData,
      host: signature.host
    })
    const fileInfo = waitForReady
      ? await waitForUploadReady(signature.ossId, { baseInterval: pollBaseInterval, increment: pollIncrement, retries: pollRetries })
      : null
    const originalFileName = fileInfo?.originalName || originalName
    return {
      contentType: file?.type || file?.raw?.type || '',
      fileName,
      originalName: originalFileName,
      originName: originalFileName,
      ossId: signature.ossId,
      url: fileInfo?.url || ''
    }
  } catch (error) {
    if (error instanceof Error) {
      throw error
    }
    throw new Error(UploadMessage.REQUEST_FAILED)
  } finally {
    if (showLoading && typeof uni !== 'undefined' && typeof uni.hideLoading === 'function') {
      uni.hideLoading()
    }
  }
}

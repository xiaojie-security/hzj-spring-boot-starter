(selector) => {
  const el = document.querySelector(selector);
  if (!el) return 'NONE';
  const tag = el.tagName.toLowerCase();
  const type = (el.getAttribute('type') || '').toLowerCase();
  const text = ((el.innerText || el.value || el.getAttribute('aria-label') || '') + '').toLowerCase();
  if (/支付|付款|下单|pay|checkout|buy now|subscribe/.test(text)) return 'PAYMENT';
  if ((tag === 'button' && type === 'submit') || (tag === 'input' && (type === 'submit' || type === 'image'))) return 'SUBMIT_FORM';
  if (/删除|移除|delete|remove|cancel order|取消订单/.test(text)) return 'DELETE';
  if (/发送|提交评论|发邮件|post comment|send message/.test(text)) return 'EXTERNAL_SEND';
  return 'NONE';
}

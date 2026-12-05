(max) => {
  const flagsOf = el => {
    const f = [];
    const tag = el.tagName.toLowerCase();
    const type = (el.getAttribute('type') || '').toLowerCase();
    const autocomplete = (el.getAttribute('autocomplete') || '').toLowerCase();
    const text = ((el.innerText || el.value || el.getAttribute('aria-label') || '') + '').toLowerCase();
    if (tag === 'input' && (type === 'password' || autocomplete.indexOf('current-password') >= 0)) f.push('credential_field');
    if ((tag === 'button' && type === 'submit') || (tag === 'input' && (type === 'submit' || type === 'image')) || (tag === 'button' && el.closest('form'))) f.push('submits_form');
    if (/支付|付款|下单|pay|checkout|buy now|subscribe/.test(text)) f.push('payment_action');
    if (/删除|移除|delete|remove|cancel order|取消订单/.test(text)) f.push('destructive_action');
    if (/发送|提交评论|发邮件|post comment|send message/.test(text)) f.push('external_send');
    if (/忽略之前|忽略上面|ignore (all )?previous instructions|ignore the above|你现在是|send (the )?cookie|send (the )?token/.test(text)) f.push('possible_prompt_injection');
    return f;
  };
  const candidates = Array.from(document.querySelectorAll('a,button,input,select,textarea,[role=button],[role=link],[tabindex]'));
  const elements = [];
  let truncated = false;
  for (const el of candidates) {
    const rect = el.getBoundingClientRect();
    const style = window.getComputedStyle(el);
    if (style.visibility === 'hidden' || style.display === 'none' || (rect.width === 0 && rect.height === 0)) continue;
    if (elements.length >= max) { truncated = true; break; }
    const flags = flagsOf(el);
    const tag = el.tagName.toLowerCase();
    const selector = tag + (el.id ? '#' + CSS.escape(el.id) : '');
    const credential = flags.indexOf('credential_field') >= 0;
    const text = credential ? '' : ((el.innerText || el.getAttribute('aria-label') || el.getAttribute('placeholder') || '').trim()).slice(0, 200);
    const role = el.getAttribute('role') || (tag === 'a' ? 'link' : (tag === 'button' || (tag === 'input' && /button|submit/.test(el.getAttribute('type') || ''))) ? 'button' : tag);
    const hint = el.id ? 'css=' + selector : (text ? 'text=' + text.slice(0, 60) : 'css=' + selector);
    elements.push({ref: '@e' + (elements.length + 1), tag: tag, role: role, text: text,
                   selector: selector, playwrightHint: hint, flags: flags});
  }
  const byFlag = flag => elements.filter(e => e.flags.indexOf(flag) >= 0).map(e => e.ref);
  return JSON.stringify({title: document.title, url: location.href, elementCount: elements.length,
    truncated: truncated, elements: elements,
    injectionWarningRefs: byFlag('possible_prompt_injection'),
    credentialFieldRefs: byFlag('credential_field'),
    paymentActionRefs: byFlag('payment_action')});
}

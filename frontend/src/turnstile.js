let loading

export function loadTurnstile() {
  if (window.turnstile) return Promise.resolve(window.turnstile)
  if (!loading) {
    loading = new Promise((resolve, reject) => {
      const script = document.createElement('script')
      const timer = setTimeout(() => fail(), 12000)
      function fail() {
        clearTimeout(timer)
        script.remove()
        loading = undefined
        reject(new Error('Verification could not load'))
      }
      window.contactTurnstileReady = () => {
        clearTimeout(timer)
        resolve(window.turnstile)
      }
      script.src =
        'https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit&onload=contactTurnstileReady'
      script.async = true
      script.onerror = fail
      document.head.appendChild(script)
    })
  }
  return loading
}

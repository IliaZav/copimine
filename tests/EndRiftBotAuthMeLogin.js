/*
 * Production test-bot AuthMe login helper.
 *
 * The local official probe never touches AuthMe: it runs with AuthMe disabled
 * and sets END_RIFT_BOT_SKIP_AUTH=1 (see EndRiftLocalAuthMode.ps1). This module
 * exists only for disposable test accounts on the production server, where
 * AuthMe preJoin is restored and the test bot has to authenticate after join.
 */
function scheduleAuthMeLogin (bot, username) {
  if (!bot) return
  if (process.env.END_RIFT_BOT_SKIP_AUTH === '1') return
  const authLogin = process.env.END_RIFT_BOT_LOGIN_PASSWORD || ''
  const authRegister = process.env.END_RIFT_BOT_REGISTER_PASSWORD || ''
  if (!authRegister && !authLogin) return
  const sendAuth = () => {
    try {
      if (!bot._client || bot._client.state !== 'play') return
      const command = authRegister
        ? `/register ${authRegister} ${authRegister}`
        : `/login ${authLogin}`
      bot.chat(command)
      console.log(`BOT_AUTH_SENT ${username} mode=${authRegister ? 'register' : 'login'}`)
    } catch (error) {
      console.error(`BOT_AUTH_SEND_ERROR ${username} ${error.stack || error}`)
    }
  }
  setTimeout(sendAuth, 1200)
  setTimeout(sendAuth, 4000)
}

module.exports = { scheduleAuthMeLogin }

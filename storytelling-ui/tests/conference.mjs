export async function checkConference(page, runId, secondPage, capture) {
  const connected = tab => tab.getByTestId('connection-status').filter({ hasText: '已连接' }).waitFor()
  const send = async (from, to, message) => {
    const field = from.locator('input[data-testid="chat-input"], [data-testid="chat-input"] input').first()
    await field.fill(message)
    await field.press('Enter')
    for (const tab of [from, to]) await tab.locator('.chat-messages').getByText(message, { exact: true }).waitFor()
  }
  await page.goto('/#/conference/create')
  await page.locator('input[data-testid="room-name"], [data-testid="room-name"] input').first().fill(`双人会议 ${runId}`)
  await page.getByTestId('room-create').click()
  await connected(page)
  await secondPage.goto(page.url())
  await connected(secondPage)
  await page.locator('.participants-list li').nth(1).waitFor()
  await secondPage.locator('.participants-list li').nth(1).waitFor()
  // Chromium uses fake capture devices, but WebRTC must still deliver real remote tracks.
  await Promise.all([page, secondPage].map(tab => tab.waitForFunction(() => {
    const media = document.querySelector('video:not(#video-local)')?.srcObject
    return media?.getVideoTracks().some(track => !track.muted && track.readyState === 'live') &&
      media.getAudioTracks().some(track => !track.muted && track.readyState === 'live')
  })))
  if (await secondPage.getByTestId('close-room').count()) throw new Error('A participant was given host controls')
  await send(page, secondPage, `主持人消息 ${runId}`)
  await capture(page, 'conference-connected')
  await secondPage.reload()
  await connected(secondPage)
  await send(secondPage, page, `重新加入 ${runId}`)
  await page.getByTestId('close-room').click()
  await Promise.all([page, secondPage].map(async tab => {
    await tab.waitForURL('**/#/conference/create')
    await tab.locator('.meeting-hub').waitFor()
    await tab.getByTestId('connection-status').waitFor({ state: 'detached' })
  }))
}

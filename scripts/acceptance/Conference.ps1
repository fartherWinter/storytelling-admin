function Invoke-ConferenceChecks($Token) {
    $operator = Get-AcceptanceToken operator $script:DevCredentials.OperatorPassword
    $rooms = '/conference/rooms'
    $name = 'QA-' + [guid]::NewGuid().ToString('N')
    $password = [guid]::NewGuid().ToString('N')
    $clients = [Collections.Generic.List[Net.WebSockets.ClientWebSocket]]::new()
    function Send-ConferenceEvent($Client, $Event) {
        $bytes = [Text.Encoding]::UTF8.GetBytes(($Event | ConvertTo-Json -Compress -Depth 8))
        $timeout = [Threading.CancellationTokenSource]::new(10000)
        try {
            $null = $Client.SendAsync([ArraySegment[byte]]::new($bytes), [Net.WebSockets.WebSocketMessageType]::Text, $true, $timeout.Token).GetAwaiter().GetResult()
        } finally { $timeout.Dispose() }
    }
    function Read-ConferenceEvent($Client, $Type) {
        $timeout = [Threading.CancellationTokenSource]::new(10000)
        $buffer = [byte[]]::new(65536)
        try {
            do {
                $length = 0
                do {
                    $chunk = $Client.ReceiveAsync([ArraySegment[byte]]::new($buffer,$length,$buffer.Length-$length), $timeout.Token).GetAwaiter().GetResult()
                    if ($chunk.MessageType -eq 'Close') { throw "WebSocket closed before $Type" }
                    $length += $chunk.Count
                } until ($chunk.EndOfMessage)
                $event = [Text.Encoding]::UTF8.GetString($buffer,0,$length) | ConvertFrom-Json
            } until ($event.type -eq $Type)
            return $event
        } finally { $timeout.Dispose() }
    }
    function Connect-Conference($Session) {
        $ticket = (Invoke-Api -Path "$room/ticket" -Token $Session).data.ticket
        if (!$ticket) { throw 'No admission ticket' }
        $url = ($script:ApiBaseURL -replace '^http', 'ws') + "/conference/ws/${id}?ticket=$ticket"
        $socket = [Net.WebSockets.ClientWebSocket]::new()
        $clients.Add($socket)
        $socket.Options.SetRequestHeader('Origin', $script:UIBaseURL)
        $timeout = [Threading.CancellationTokenSource]::new(10000)
        try {
            $null = $socket.ConnectAsync([uri]$url, $timeout.Token).GetAwaiter().GetResult()
        } catch { throw 'WebSocket connection failed' } finally { $timeout.Dispose() }
        Send-ConferenceEvent $socket @{type='join';roomId=$id}
        $joined = Read-ConferenceEvent $socket 'room_joined'
        Assert-Check ($joined.roomId -eq $id -and $joined.peerId) 'WebSocket attached to admitted participant'
        return $socket
    }
    Assert-Check ((Invoke-Api -Path "$rooms/recent" -Method GET).HttpStatus -eq 401) 'Anonymous conference access denied'
    Assert-Check ((Invoke-Api -Path "$rooms/$name" -Method GET -Token $Token).HttpStatus -eq 404) 'Unknown meeting returns 404'
    Assert-Check ((Invoke-Api -Path $rooms -Token $Token -Body @{name=$name;isPrivate=$true}).HttpStatus -eq 400) 'Private meeting requires password'
    Assert-Check ((Invoke-Api -Path $rooms -Token $operator -Body @{name=$name}).HttpStatus -eq 403) 'Viewer cannot create a meeting'
    $created = Invoke-Api -Path $rooms -Token $Token -Body @{name=$name;maxParticipants=2;isPrivate=$true;password=$password}
    $id = $created.data.roomId
    Assert-Check ($created.code -eq '200' -and $id -and $created.data.hostId -eq '1' -and !$created.data.password) 'Private meeting created by signed-in host'
    $room = "$rooms/$id"
    $closed = $false
    try {
        $recent = (Invoke-Api -Path "$rooms/recent" -Method GET -Token $operator).data
        Assert-Check ($recent.roomId -contains $id) 'Meeting listed in recent rooms'
        Assert-Check ((Invoke-Api -Path "$room/ticket" -Token $operator).HttpStatus -eq 403) 'Ticket requires admission'
        Assert-Check ((Invoke-Api -Path "$room/join" -Token $operator -Body @{password='incorrect'}).HttpStatus -eq 403) 'Incorrect room password denied'
        $hostPeer = (Invoke-Api -Path "$room/join" -Token $Token -Body @{}).data
        Assert-Check ($hostPeer.isHost -and $hostPeer.userId -eq '1') 'Host admitted'
        $first = Connect-Conference $Token
        $guest = (Invoke-Api -Path "$room/join" -Token $operator -Body @{password=$password}).data
        Assert-Check (!$guest.isHost -and $guest.userId -and $guest.userId -ne '1') 'Participant admitted by password'
        $second = Connect-Conference $operator
        $peer = Read-ConferenceEvent $first 'new_peer'
        Assert-Check ($peer.initiator -and $peer.peerId -eq $guest.peerId) 'Existing participant initiates signalling'
        $participants = (Invoke-Api -Path "$room/participants" -Token $Token -Method GET).data
        Assert-Check ($participants.totalCount -eq 2) 'REST and sockets agree on two participants'
        Send-ConferenceEvent $first @{type='chat_message';content=$name}
        $message = Read-ConferenceEvent $second 'chat_message'
        Assert-Check ($message.content -eq $name -and $message.senderId -eq $hostPeer.peerId) 'Guest receives host chat'
        $second.Dispose()
        $left = Read-ConferenceEvent $first 'peer_left'
        Assert-Check ($left.peerId -eq $guest.peerId) 'Disconnect removes participant'
        $rejoin = (Invoke-Api -Path "$room/join" -Token $operator -Body @{password=$password}).data
        Assert-Check ($rejoin.peerId -and $rejoin.peerId -ne $guest.peerId) 'Reconnection receives a new peer id'
        $second = Connect-Conference $operator
        Send-ConferenceEvent $second @{type='chat_message';content='reply'}
        $reply = Read-ConferenceEvent $first 'chat_message'
        Assert-Check ($reply.content -eq 'reply' -and $reply.senderId -eq $rejoin.peerId) 'Host receives reconnected guest chat'
        Assert-Check ((Invoke-Api -Path $room -Token $operator -Method DELETE).HttpStatus -eq 403) 'Participant cannot close the meeting'
        $end = Invoke-Api -Path $room -Token $Token -Method DELETE
        $closed = $end.code -eq '200'
        Assert-Check ($closed -and (Read-ConferenceEvent $second 'room_updated').status -eq 'CLOSED') 'Host closes room and notifies guest'
        Assert-Check ((Read-ConferenceEvent $first 'room_updated').status -eq 'CLOSED') 'Host also receives terminal status before socket closure'
        Assert-Check ((Invoke-Api -Path "$room/join" -Token $Token -Body @{}).HttpStatus -eq 409) 'Closed meeting rejects re-entry'
        $count = Invoke-DevSql "SELECT COUNT(*) FROM conference_room r JOIN conference_message m ON r.room_id=m.room_id WHERE r.room_id='$id' AND r.status='CLOSED' AND LENGTH(r.password_hash)=60;"
        Assert-Check ([int]$count -eq 2) 'Meeting, password hash, and both messages persisted'
    } finally {
        foreach ($client in $clients) { $client.Dispose() }
        if (!$closed) { $null = Invoke-Api -Path $room -Token $Token -Method DELETE }
        Invoke-DevSql "DELETE FROM conference_room WHERE room_id='$id' AND room_name='$name';" | Out-Null
    }
}

<?php

namespace Rishadblack\SyllooAppNative;

use Rishadblack\SyllooAppNative\Events\LiveClosed;
use Rishadblack\SyllooAppNative\Events\LiveConnected;
use Rishadblack\SyllooAppNative\Events\LiveJoined;
use Rishadblack\SyllooAppNative\Events\LiveReceived;
use Rishadblack\SyllooAppNative\Support\Bridge;

/**
 * The office's live commands while the app is open (bridge functions Live.*, android-pos-plan.md N4): one socket in
 * the Pusher protocol 7 to the office's Reverb, kept open by the phone (pings, opened again after a growing pause when
 * lost). The socket's id arrives as {@see LiveConnected}; the app has its private channel signed by the office (the
 * office's broadcasting auth, with the device's key added on the PHP side) and calls {@see subscribe()}; the office's
 * answer is {@see LiveJoined}; each event of the channel comes as {@see LiveReceived}; a lost socket as
 * {@see LiveClosed}. Off unless the app turns on `sylloo-app-native.features.live`: every call then answers
 * `not_set_up`. Nothing here knows what a command means.
 */
class Live
{
    public const NOT_SET_UP = 'not_set_up';

    public function enabled(): bool
    {
        return (bool) config('sylloo-app-native.features.live', false);
    }

    /**
     * Open the socket (or, when it is already open to this address, say {@see LiveConnected} again). Answers
     * `connecting`, `connected`, `not_set_up`, or `failed` (a refused address, no phone).
     *
     * `origin` is the business's own address (`https://shop.sylloo.app`), sent as the socket's Origin header: the
     * office's Reverb refuses a socket without an allowed one. Left out when it is not a bare scheme://host[:port].
     *
     * @param  array{host?: string|null, port?: int|string|null, scheme?: string|null, key?: string|null, origin?: string|null}  $socket
     */
    public function start(array $socket): string
    {
        if (! $this->enabled()) {
            return self::NOT_SET_UP;
        }

        if (blank($socket['host'] ?? null) || blank($socket['key'] ?? null)) {
            return 'failed';
        }

        $origin = is_string($socket['origin'] ?? null) ? strtolower(trim($socket['origin'])) : null;

        $answer = Bridge::call('Live.Start', array_filter([
            'host' => (string) $socket['host'],
            'port' => is_numeric($socket['port'] ?? null) ? (int) $socket['port'] : null,
            'scheme' => (string) ($socket['scheme'] ?? 'https'),
            'key' => (string) $socket['key'],
            'origin' => $origin !== null && preg_match('#^https?://[a-z0-9.-]{1,253}(:[0-9]{1,5})?$#', $origin) === 1 ? $origin : null,
        ], fn ($value) => $value !== null));

        return is_string($answer['status'] ?? null) ? $answer['status'] : 'failed';
    }

    /**
     * Join a private channel with the office's signature (`auth`, and `channel_data` for a presence channel).
     * Answers `sent`, `not_connected`, `not_set_up` or `failed`.
     */
    public function subscribe(string $channel, string $auth, ?string $channelData = null): string
    {
        if (! $this->enabled()) {
            return self::NOT_SET_UP;
        }

        $answer = Bridge::call('Live.Subscribe', array_filter([
            'channel' => $channel,
            'auth' => $auth,
            'channel_data' => $channelData,
        ], fn ($value) => $value !== null));

        return is_string($answer['status'] ?? null) ? $answer['status'] : 'failed';
    }

    public function stop(): bool
    {
        if (! $this->enabled()) {
            return false;
        }

        return (Bridge::call('Live.Stop')['status'] ?? null) === 'stopped';
    }

    /**
     * `connected`, `connecting`, `stopped`, `not_set_up`, or null off the phone.
     *
     * @return array{status: string, socket_id: string|null, channels: list<string>}|null
     */
    public function status(): ?array
    {
        if (! $this->enabled()) {
            return ['status' => self::NOT_SET_UP, 'socket_id' => null, 'channels' => []];
        }

        $answer = Bridge::call('Live.Status');

        if ($answer === null) {
            return null;
        }

        return [
            'status' => (string) ($answer['status'] ?? 'stopped'),
            'socket_id' => filled($answer['socket_id'] ?? null) ? (string) $answer['socket_id'] : null,
            'channels' => array_values(array_filter((array) ($answer['channels'] ?? []), 'is_string')),
        ];
    }
}

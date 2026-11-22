<?php

use Native\Mobile\Testing\Native;
use Rishadblack\SyllooAppNative\Events\LiveReceived;
use Rishadblack\SyllooAppNative\Live;
use Rishadblack\SyllooAppNative\Support\FeatureManifest;

/*
 * Live.* (android-pos-plan.md N4): the office's live commands while the app is open. Off unless the app turns on
 * features.live; it needs no permission of its own.
 */

beforeEach(function () {
    $this->bridge = Native::fakeBridge();
});

it('answers not_set_up without asking the phone while switched off', function () {
    $live = app(Live::class);

    expect($live->enabled())->toBeFalse()
        ->and($live->start(['host' => 'ws.sylloo.app', 'key' => 'abc']))->toBe('not_set_up')
        ->and($live->subscribe('private-pos.terminal.1', 'key:sig'))->toBe('not_set_up')
        ->and($live->stop())->toBeFalse()
        ->and($live->status()['status'])->toBe('not_set_up');

    $this->bridge->assertNothingCalled();
});

describe('switched on', function () {
    beforeEach(function () {
        config()->set('sylloo-app-native.features.live', true);
    });

    it('opens the socket with the address of the office', function () {
        $this->bridge->respondTo('Live.Start', ['status' => 'connecting']);

        expect(app(Live::class)->start(['host' => 'ws.sylloo.app', 'port' => '443', 'scheme' => 'https', 'key' => 'abc']))->toBe('connecting');

        $this->bridge->assertCalled('Live.Start', fn ($p) => $p === ['host' => 'ws.sylloo.app', 'port' => 443, 'scheme' => 'https', 'key' => 'abc']);
    });

    it('sends the business address as the socket origin, and no origin that is not a bare address', function (?string $origin, ?string $sent) {
        $this->bridge->respondTo('Live.Start', ['status' => 'connecting']);

        app(Live::class)->start(['host' => 'ws.sylloo.app', 'key' => 'abc', 'origin' => $origin]);

        $this->bridge->assertCalled('Live.Start', fn ($p) => ($p['origin'] ?? null) === $sent);
    })->with([
        'business address' => ['https://Shop.sylloo.app', 'https://shop.sylloo.app'],
        'local with port' => ['http://new.localtest.me:8088', 'http://new.localtest.me:8088'],
        'with a path' => ['https://shop.sylloo.app/pos', null],
        'not an address' => ['javascript:alert(1)', null],
        'none' => [null, null],
    ]);

    it('does not ask the phone without a host or key', function () {
        expect(app(Live::class)->start(['host' => null, 'key' => 'abc']))->toBe('failed');

        $this->bridge->assertNothingCalled();
    });

    it('joins a channel with the office signature', function () {
        $this->bridge->respondTo('Live.Subscribe', ['status' => 'sent']);

        expect(app(Live::class)->subscribe('private-pos.terminal.7', 'key:sig'))->toBe('sent');

        $this->bridge->assertCalled('Live.Subscribe', fn ($p) => $p === ['channel' => 'private-pos.terminal.7', 'auth' => 'key:sig']);
    });

    it('reads the status of the socket', function () {
        $this->bridge->respondTo('Live.Status', ['status' => 'connected', 'socket_id' => '1.2', 'channels' => ['private-pos.terminal.7']]);

        expect(app(Live::class)->status())->toBe(['status' => 'connected', 'socket_id' => '1.2', 'channels' => ['private-pos.terminal.7']]);
    });

    it('adds no permission to the build', function () {
        $manifest = '<manifest><application></application></manifest>';

        expect(FeatureManifest::apply($manifest, ['live' => true]))->toBe($manifest)
            ->and(FeatureManifest::values(['live' => true]))->toContain('<bool name="sylloo_feature_live">true</bool>');
    });
});

it('reads an event data as an array', function () {
    expect((new LiveReceived('.update_event', 'private-pos.terminal.7', '{"action":"lock"}'))->payload())->toBe(['action' => 'lock'])
        ->and((new LiveReceived('.update_event', 'private-pos.terminal.7', 'nope'))->payload())->toBe([]);
});

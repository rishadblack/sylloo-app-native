<?php

use Native\Mobile\Testing\Native;
use Rishadblack\SyllooAppNative\SecondScreen;
use Rishadblack\SyllooAppNative\Support\FeatureManifest;

/*
 * Display.Screens / Display.Show / Display.Hide (features.display): the app's own page on the device's second screen
 * (a POS terminal's customer display). Off unless switched on; adds nothing to the build but its boolean.
 */

beforeEach(function () {
    $this->bridge = Native::fakeBridge();
});

it('answers not_set_up without asking the phone while switched off', function () {
    $screen = app(SecondScreen::class);

    expect($screen->enabled())->toBeFalse()
        ->and($screen->screens())->toBe([])
        ->and($screen->show('<p>Total</p>'))->toBe('not_set_up')
        ->and($screen->hide())->toBe('not_set_up');

    $this->bridge->assertNothingCalled();
});

it('adds nothing to the build but the switch', function () {
    $manifest = '<manifest><application></application></manifest>';

    expect(FeatureManifest::apply($manifest, ['display' => true]))->toBe($manifest)
        ->and(FeatureManifest::values(['display' => true]))->toContain('<bool name="sylloo_feature_display">true</bool>');
});

describe('switched on', function () {
    beforeEach(function () {
        config()->set('sylloo-app-native.features.display', true);
    });

    it('lists the second screens', function () {
        $this->bridge->respondTo('Display.Screens', ['status' => 'listed', 'screens' => [
            ['id' => 2, 'name' => 'HDMI', 'width' => 1920, 'height' => 1080],
            'rubbish',
        ]]);

        expect(app(SecondScreen::class)->screens())->toBe([['id' => 2, 'name' => 'HDMI', 'width' => 1920, 'height' => 1080]]);
    });

    it('shows the page, and says when there is no second screen', function () {
        $this->bridge->respondTo('Display.Show', ['status' => 'shown']);

        expect(app(SecondScreen::class)->show('<p>Total 120</p>'))->toBe('shown');
        $this->bridge->assertCalled('Display.Show', fn ($p) => $p === ['html' => '<p>Total 120</p>']);

        $this->bridge->respondTo('Display.Show', ['status' => 'no_screen']);
        expect(app(SecondScreen::class)->show('<p>Total 120</p>'))->toBe('no_screen');
    });

    it('refuses an empty or too big page without asking the phone, and calls anything else failed', function () {
        $screen = app(SecondScreen::class);

        expect($screen->show('  '))->toBe('failed')
            ->and($screen->show(str_repeat('x', SecondScreen::MAX_BYTES + 1)))->toBe('too_big');
        $this->bridge->assertNotCalled('Display.Show');

        $this->bridge->respondTo('Display.Show', ['status' => 'weird']);
        expect($screen->show('<p>x</p>'))->toBe('failed');
    });

    it('takes the page off the second screen', function () {
        $this->bridge->respondTo('Display.Hide', ['status' => 'hidden']);

        expect(app(SecondScreen::class)->hide())->toBe('hidden');
        $this->bridge->assertCalled('Display.Hide');
    });
});

/*
 * Soovee TV's side of ORB's native layer: comes after ORB's natives/android.js and answers its questions here in the
 * page. Only what the page cannot know goes to the app, through window.sooveeTv. The same file runs on the Mac
 * (tools/hbbtv/serve.py) with a stand-in for the app.
 */
(function() {
    const RED = 0x1, ALL_KEYS = 0x1 | 0x2 | 0x4 | 0x8 | 0x10 | 0x20 | 0x100;
    const tv = window.sooveeTv;
    let keys = RED;

    // The picture is under the page, not in it: the video object only has to stay clear.
    window.__orbSkipWindowPunch = true;
    // The browser knows no such plugin and would write that into the picture; the object keeps its size and place.
    const clear = document.createElement('style');
    clear.textContent = 'object[type="video/broadcast"],object[type^="application/oipf"]{opacity:0!important}';
    (document.head || document.documentElement).appendChild(clear);

    function channel() {
        const now = JSON.parse(tv.channel());
        return Object.assign({valid: true, channelType: 0, idType: 16, nid: now.onid, tsid: 0, hidden: false, sourceID: 0,
            ccid: 'ccid:' + now.onid + '.' + now.sid, terminalChannel: now.majorChannel}, now);
    }

    const video = {name: 'MP4_AVC_HD_25_HEAAC', type: 'video/mp4', transport: 'http dash'};
    const answers = {
        'Broadcast.getCurrentChannel': channel,
        'Broadcast.getCurrentChannelForEvent': channel,
        'Broadcast.getChannelList': () => [channel()],
        'Broadcast.setVideoRectangle': () => {}, // watched below
        // The page plays its own video: the tuner's sound and picture have to make way.
        'Broadcast.setPresentationSuspended': (p) => tv.suspend(!!p.presentationSuspended),
        'Broadcast.setChannelToNull': () => 0,
        'Broadcast.setChannelToCcid': () => 5,
        'Broadcast.setChannelToTriplet': () => 5,
        'Broadcast.setChannelToDsd': () => 5,
        'Broadcast.getVolume': () => 100,
        'Broadcast.setVolume': () => false,
        'Broadcast.getProgrammes': () => [],
        'Broadcast.getComponents': () => [{type: 0, id: 'v', componentTag: 0, pid: 1, encoding: 'HEVC', encrypted: false, aspectRatio: 1.78, active: true}],
        'Broadcast.addStreamEventListener': () => -1,
        'Programme.getParentalRating': () => ({contentID: '', ratings: [], DRMSystemID: '', blocked: false}),
        'Programme.getSIDescriptors': () => [],
        'Manager.createApplication': (p) => {
            tv.open(new URL(p.url, document.baseURI).href);
            return true;
        },
        'Manager.destroyApplication': () => tv.close(),
        'Manager.showApplication': () => tv.show(true),
        'Manager.hideApplication': () => tv.show(false),
        'Manager.getFreeMem': () => 64 * 1024 * 1024,
        'Manager.getKeyValues': () => keys,
        'Manager.getOtherKeyValues': () => [],
        'Manager.getKeyMaximumValue': () => ALL_KEYS,
        'Manager.getKeyMaximumOtherKeys': () => [],
        'Manager.setKeyValue': (p) => {
            keys = p.value & ALL_KEYS;
            tv.keys(keys);
            return keys;
        },
        'Manager.getApplicationScheme': () => 'urn:dvb:metadata:cs:LinkedApplicationCS:2019:1.1',
        'Manager.getApplicationHowRelatedHref': () => null,
        'ParentalControl.getRatingSchemes': () => [],
        'ParentalControl.getThreshold': () => ({name: '', scheme: '', value: 255, labels: 0, region: null}),
        'ParentalControl.isRatingBlocked': () => false,
        'ParentalControl.getPINLength': () => 4,
        'ParentalControl.verifyPIN': () => 1,
        'Configuration.getCapabilities': () => ({optionStrings: [], profileNameFragments: ['+DVB_T2', '+TRICKMODE'], parentalSchemes: [],
            broadcastUrns: ['urn:dvb:dvbt2'], displaySizeWidth: '144', displaySizeHeight: '81', displaySizeMeasurementType: 'built-in'}),
        'Configuration.getAudioProfiles': () => [{name: 'MPEG1_L3', type: 'audio/mpeg'}, {name: 'HEAAC', type: 'audio/mp4'}],
        'Configuration.getVideoProfiles': () => [video, {name: 'MP4_AVC_SD_25_HEAAC', type: 'video/mp4', transport: 'http dash'}],
        'Configuration.getVideoDisplayFormats': () => [{width: 1920, height: 1080, frameRate: 50, bitDepth: 8, colorimetry: 'bt709'}],
        'Configuration.getExtraSDVideoDecodes': () => 0,
        'Configuration.getExtraHDVideoDecodes': () => 0,
        'Configuration.getExtraUHDVideoDecodes': () => 0,
        'Configuration.getBroadbandCapabilities': () => null,
        'Configuration.getBroadcastCapabilities': () => null,
        'Configuration.getLocalSystem': () => ({valid: true, modelName: 'Soovee TV', vendorName: 'Soovee', softwareVersion: '1', hardwareVersion: '1'}),
        'Configuration.getPreferredAudioLanguage': () => 'cze',
        'Configuration.getPreferredAudioLanguage47': () => 'cs-CZ',
        'Configuration.getPreferredSubtitleLanguage': () => 'cze',
        'Configuration.getPreferredSubtitleLanguage47': () => 'cs-CZ',
        'Configuration.getPreferredUILanguage': () => 'cze',
        'Configuration.getCountryId': () => 'CZE',
        'Configuration.getSubtitlesEnabled': () => false,
        'Configuration.getAudioDescriptionEnabled': () => false,
        'Configuration.getCleanAudioEnabled': () => false,
        'Configuration.getDttNetworkIds': () => [channel().onid],
        // Nobody needs to tell this television from another one.
        'Configuration.getDeviceId': () => '',
        'Configuration.requestAccessToDistinctiveIdentifier': () => {
            setTimeout(() => document.dispatchBridgeEvent('accesstodistinctiveidentifier', {allowAccess: false}), 0);
        },
        'Configuration.getPrimaryDisplay': () => ({horizontalResolution: 1920, verticalResolution: 1080, frameRate: 50, bitDepth: 8, colorimetry: 'bt709'}),
        'MediaSynchroniser.instantiate': () => -1,
        'MediaSwitcher.instantiate': () => -1,
        'Drm.getSupportedDRMSystemIDs': () => [],
        'Drm.canPlayContent': () => false,
        'Drm.canRecordContent': () => false,
        'Drm.setActiveDRM': () => false,
    };

    hbbtv.native.request = function(method, params) {
        const answer = answers[method];
        if (!answer) console.warn('soovee: no answer to ' + method);
        const result = answer ? answer(params || {}) : undefined;
        return {result: result === undefined ? null : result};
    };
    hbbtv.native.isDebugBuild = () => false;

    /**
     * Where the page wants the live picture. ORB looks only at the object's own style and misses a new style sheet or
     * a moved parent; ČT's teletext shrinks the picture that way.
     */
    let place = '';
    function follow() {
        let at = [0, 0, 1280, 720];
        for (const object of document.querySelectorAll('object[type="video/broadcast"]')) {
            if (object.playState !== 1 && object.playState !== 2) continue;
            const box = object.getBoundingClientRect();
            const seen = box.width > 0 && box.height > 0 && getComputedStyle(object).visibility !== 'hidden';
            if (!object.fullScreen) at = seen ? [box.left, box.top, box.width, box.height].map(Math.round) : [-1280, -720, 1280, 720];
            break;
        }
        if (at.join() === place) return;
        place = at.join();
        tv.picture(at[0], at[1], at[2], at[3]);
    }
    if (window.top === window) setInterval(follow, 250);

    /** A key of the remote, by its HbbTV code. */
    document.sooveeKey = function(type, code) {
        const event = new KeyboardEvent(type, {bubbles: true, cancelable: true});
        Object.defineProperty(event, 'keyCode', {value: code});
        Object.defineProperty(event, 'which', {value: code});
        (document.activeElement || document.body || document.documentElement).dispatchEvent(event);
    };
})();

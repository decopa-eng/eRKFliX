import unittest
from summarize_media3 import summarize


def event(kind, t, pos, value):
    return f'D/EventLogger: {kind} [eventTime={t}, mediaPos={pos}, window=0, period=0, {value}]'


class SummaryTests(unittest.TestCase):
    def good(self):
        return [event('videoDecoderInitialized', 0.5, 0, 'c2.vendor.hevc.decoder'),
                event('videoInputFormat', 0.6, 0, 'mimeType=video/hevc, res=3840x2160'),
                event('videoSize', 0.7, 0, 'w=3840, h=2160'),
                event('renderedFirstFrame', 0.8, 0, 'Surface(name=demo)'),
                event('audioInputFormat', 1, 0.2, 'mimeType=audio/eac3-joc, channels=6'),
                event('droppedFrames', 2, 1.2, '3')]

    def test_4k_observation_not_full_gate(self):
        r = summarize(self.good())
        self.assertTrue(r['native_4k_observation'])
        self.assertEqual(r['device_gate'], 'UNVERIFIED')
        self.assertEqual(r['immersive_audio_output'], 'UNVERIFIED')
        self.assertEqual(r['reported_dropped_frames'], 3)

    def test_manifest_is_not_rendering(self):
        self.assertFalse(summarize([self.good()[1]])['native_4k_observation'])

    def test_1080p_first_frame(self):
        lines = self.good()
        lines[2] = event('videoSize', 0.7, 0, 'w=1920, h=1080')
        self.assertFalse(summarize(lines)['native_4k_observation'])

    def test_missing_first_frame(self):
        self.assertFalse(summarize(self.good()[:3])['native_4k_observation'])

    def test_reset_and_error(self):
        self.assertFalse(summarize(self.good()+[event('state', 0.1, 0, 'READY')])['native_4k_observation'])
        self.assertFalse(summarize(self.good()+['D/EventLogger: playerFailed [eventTime=3.00, mediaPos=1.00,'])['native_4k_observation'])

    def test_seek_is_not_duration(self):
        r = summarize(self.good()+[event('state', 3, 300, 'READY')])
        self.assertEqual(r['max_observed_media_position_s'], 300)
        self.assertEqual(r['device_gate'], 'UNVERIFIED')

    def test_secret_not_exported(self):
        r = summarize([event('audioInputFormat', 0, 0, 'mimeType=audio/aac, uri=https://test.invalid/?token=SECRET')])
        self.assertNotIn('SECRET', str(r))

    def test_empty(self):
        self.assertFalse(summarize([])['native_4k_observation'])


if __name__ == '__main__':
    unittest.main()

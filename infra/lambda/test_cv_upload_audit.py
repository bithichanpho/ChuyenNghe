import sys, types, unittest
from unittest import mock

sys.modules.setdefault("boto3", types.SimpleNamespace(resource=lambda *a, **k: None))
sys.path.insert(0, __file__.rsplit("/", 1)[0] if "/" in __file__ else ".")
import cv_upload_audit as m  # noqa: E402


class AuditTest(unittest.TestCase):
    def test_records_each_object(self):
        table = mock.Mock()
        with mock.patch.object(m, "_get_table", return_value=table):
            event = {"Records": [{
                "eventName": "ObjectCreated:Put", "eventTime": "2026-11-25T10:00:00.000Z",
                "s3": {"bucket": {"name": "b"}, "object": {"key": "cv/abc%2Bdef.pdf", "size": 1234}}}]}
            self.assertEqual(m.lambda_handler(event, None), {"recorded": 1})
        item = table.put_item.call_args.kwargs["Item"]
        self.assertEqual(item["objectKey"], "cv/abc+def.pdf")
        self.assertEqual(item["kind"], "cv")
        self.assertEqual(item["sizeBytes"], 1234)

    def test_ignores_empty_event(self):
        self.assertEqual(m.lambda_handler({}, None), {"recorded": 0})


if __name__ == "__main__":
    unittest.main()

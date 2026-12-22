"""Lambda: ghi nhat ky moi khi co CV/avatar duoc tai len S3 vao bang DynamoDB.

Luong: Nguoi dung upload CV -> Spring Boot (Elastic Beanstalk) ghi vao S3
       -> S3 Event Notification (ObjectCreated) -> Lambda nay -> DynamoDB "ChuyenNgheUploadAudit".

Bien moi truong (tuy chon): TABLE_NAME (mac dinh ChuyenNgheUploadAudit).
Quyen: dung LabRole co san trong AWS Academy Learner Lab.
"""
import os
import urllib.parse

import boto3

_table = None


def _get_table():
    global _table
    if _table is None:
        _table = boto3.resource("dynamodb").Table(os.environ.get("TABLE_NAME", "ChuyenNgheUploadAudit"))
    return _table


def lambda_handler(event, context):
    recorded = 0
    for record in event.get("Records", []):
        s3 = record.get("s3", {})
        key = urllib.parse.unquote_plus(s3.get("object", {}).get("key", ""))
        if not key:
            continue
        _get_table().put_item(Item={
            "objectKey": key,                              # partition key
            "uploadedAt": record.get("eventTime", ""),     # sort key (ISO-8601)
            "bucket": s3.get("bucket", {}).get("name", ""),
            "kind": key.split("/")[0],                     # cv | application-cv | avatars
            "sizeBytes": int(s3.get("object", {}).get("size", 0)),
            "eventName": record.get("eventName", ""),
        })
        recorded += 1
    print(f"Da ghi {recorded} ban ghi vao DynamoDB")
    return {"recorded": recorded}

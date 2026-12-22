#!/usr/bin/env bash
# Dong goi ung dung thanh file zip de upload len Elastic Beanstalk.
# Ket qua: target/chuyennghe-beanstalk.zip  (chuyennghe.jar + Procfile + .platform/)
set -euo pipefail
cd "$(dirname "$0")/.."

./mvnw -B -q clean package -DskipTests

rm -f target/chuyennghe-beanstalk.zip
stage=target/bundle
rm -rf "$stage" && mkdir -p "$stage"
cp target/chuyennghe.jar "$stage/chuyennghe.jar"
cp Procfile "$stage/Procfile"
cp -r .platform "$stage/.platform"
(cd "$stage" && zip -q -r ../chuyennghe-beanstalk.zip . -x '.*DS_Store')
echo "Da tao: target/chuyennghe-beanstalk.zip"
unzip -l target/chuyennghe-beanstalk.zip

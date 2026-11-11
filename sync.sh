#!/bin/bash
rsync -a --delete --exclude build --exclude .gradle --exclude .gradle-home --exclude .android-user-home --exclude local.properties --exclude logs --exclude build-output --exclude .tools --exclude .api /home/raj/NoteSphere/ himtenduh:RJ/NoteSphere/

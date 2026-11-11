#!/bin/bash
ssh himtenduh "source ~/RJ/NoteSphere/env.sh; mkdir -p ~/RJ/NoteSphere/logs; cd ~/RJ/NoteSphere && gradle --console=plain $* > ~/RJ/NoteSphere/logs/gw.log 2>&1; echo exit=\$?; grep -E '^(e|w): |FAILED|BUILD|tests completed|error:' ~/RJ/NoteSphere/logs/gw.log | grep -v '^w:' | head -60"

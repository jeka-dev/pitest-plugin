# PIT plugin sample

A small project whose tests leave a mutant alive (`isPositive(0)` is not tested).

From this directory, after building the plugin with `./jeka jekasrc: test pack` from the repo root:

```shell
../../jeka pitest: run                      # passes: the mutation score is above 50%
../../jeka pitest: run mutationThreshold=100  # fails: a mutant survives
```

The HTML report is in `jeka-output/pitest/index.html`.

for (const files of ["*", ".*"]) {
    config.files.push({
        pattern: process.env.WASI_TESTSUITE + "/tests/**/" + files,
        included: false,
        served: true,
        watched: false,
    });
}

config.client.testsuite = "/absolute" + process.env.WASI_TESTSUITE;

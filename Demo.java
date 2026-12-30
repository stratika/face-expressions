///usr/bin/env jbang "$0" "$@" ; exit $?
//JAVA 25
//DESCRIPTION Watch a neural network learn expressions of faces, from nothing, on the GPU. jitNN, TornadoVM
//DEPS ai.beestream:jitnn-nn:0.3.0
//DEPS io.github.beehive-lab:tornado-runtime:8.3.0-jdk22plus
//DEPS io.github.beehive-lab:tornado-drivers-metal:8.3.0-jdk22plus
//DEPS io.github.beehive-lab:tornado-drivers-cuda:8.3.0-jdk22plus
//DEPS io.github.beehive-lab:tornado-cublas:8.3.0-jdk22plus
//DEPS io.github.beehive-lab:tornado-cudnn:8.3.0-jdk22plus
//DEPS io.github.beehive-lab:tornado-cufft:8.3.0-jdk22plus
//DEPS io.github.beehive-lab:tornado-cusparse:8.3.0-jdk22plus
//DEPS io.github.beehive-lab:tornado-cutlass:8.3.0-jdk22plus
//DEPS io.github.beehive-lab:tornado-mlx:8.3.0-jdk22plus
//DEPS io.github.beehive-lab:tornado-nccl:8.3.0-jdk22plus
//SOURCES src/main/java/faces/Bench.java
//SOURCES src/main/java/faces/Emotion.java
//SOURCES src/main/java/faces/Face.java
//SOURCES src/main/java/faces/Learner.java
//SOURCES src/main/java/faces/Main.java
//SOURCES src/main/java/faces/School.java
//SOURCES src/main/java/faces/Window.java
//FILES face-expressions/faces.zip=data/faces.zip
//FILES face-expressions/LICENSES.md=LICENSES.md
//FILES face-expressions/fontconfig.properties=src/main/resources/fontconfig.properties
//FILES META-INF/native-image/io.github.stratika/face-expressions/reachability-metadata.json=src/main/resources/META-INF/native-image/io.github.stratika/face-expressions/reachability-metadata.json
//FILES META-INF/native-image/io.github.stratika/face-expressions/native-image.properties=src/main/resources/META-INF/native-image/io.github.stratika/face-expressions/native-image.properties
//RUNTIME_OPTIONS --enable-native-access=ALL-UNNAMED -Xmx3g -XX:MaxDirectMemorySize=6g
//FILES META-INF/native-image/faces/reachability-metadata.json=src/main/resources/META-INF/native-image/faces/reachability-metadata.json
//NATIVE_OPTIONS --no-fallback -H:+UnlockExperimentalVMOptions -H:+ForeignAPISupport --enable-native-access=ALL-UNNAMED -H:IncludeResources=face-expressions/.* --add-modules=jdk.unsupported,java.management,jdk.management

/** Opens the demo with JBang: "jbang Demo.java". */
public class Demo {
    public static void main(String[] args) throws Exception {
        faces.Main.main(args);
    }
}

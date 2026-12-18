{
  description = "Rex Android — OP-XY matte black Pixel Fold HOME launcher, native libghostty-vt Rex terminal, AppWidgetHost, Spotlight, WebApp windows & Lattice verification";

  inputs = {
    nixpkgs.url = "github:NixOS/nixpkgs/4fe25e12eb9f4c744966dd3de5a05246cf098601";
  };

  outputs = { self, nixpkgs }:
    let
      system = "x86_64-linux";
      pkgs = import nixpkgs {
        inherit system;
        config = {
          allowUnfree = true;
          android_sdk.accept_license = true;
        };
      };
      rexAndroid = pkgs.callPackage ./default.nix { };
      # Matches default.nix's exact androidComposition so Nix shares one store derivation.
      androidComposition = pkgs.androidenv.composeAndroidPackages {
        platformVersions = [ "35" ];
        buildToolsVersions = [ "35.0.0" ];
        includeEmulator = false;
        includeSystemImages = false;
        includeNDK = true;
        ndkVersions = [ "27.0.12077973" ];
      };
      androidSdk = "${androidComposition.androidsdk}/libexec/android-sdk";
    in
    {
      packages.${system} = {
        default = rexAndroid;
        rex-android = rexAndroid;
        libghostty-vt-android-arm64 = rexAndroid.passthru.libghosttyVtAndroid;
      };

      checks.${system} = {
        apk = rexAndroid;

        static-contracts = pkgs.stdenvNoCC.mkDerivation {
          pname = "rex-android-static-contracts";
          version = rexAndroid.version;
          src = ./.;

          nativeBuildInputs = [
            pkgs.bash
            pkgs.coreutils
            pkgs.gnugrep
            pkgs.findutils
          ];

          dontConfigure = true;

          buildPhase = ''
            runHook preBuild
            (set -o pipefail; bash ./scripts/qa/static-contracts.sh | tee "$TMPDIR/static-contracts.log")
            runHook postBuild
          '';

          installPhase = ''
            runHook preInstall
            install -Dm644 "$TMPDIR/static-contracts.log" "$out/static-contracts.log"
            runHook postInstall
          '';
        };

        unit-tests = pkgs.stdenvNoCC.mkDerivation {
          pname = "rex-android-unit-tests";
          version = rexAndroid.version;
          src = ./.;

          nativeBuildInputs = [
            pkgs.bash
            pkgs.coreutils
            pkgs.findutils
            pkgs.gnugrep
            pkgs.jdk21_headless
          ];

          dontConfigure = true;

          buildPhase = ''
            runHook preBuild
            export ANDROID_SDK_ROOT="${androidSdk}"
            export JAVA_HOME="${pkgs.jdk21_headless}"
            (set -o pipefail; bash ./scripts/qa/compile-and-unit-test.sh | tee "$TMPDIR/unit-tests.log")
            runHook postBuild
          '';

          installPhase = ''
            runHook preInstall
            install -Dm644 "$TMPDIR/unit-tests.log" "$out/unit-tests.log"
            runHook postInstall
          '';
        };
      };

      devShells.${system}.default = pkgs.mkShell {
        packages = [
          pkgs.android-tools
          pkgs.jdk21_headless
          pkgs.shellcheck
          pkgs.zig_0_16
        ];
      };
    };
}

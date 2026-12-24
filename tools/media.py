"""按需拉取并校验 free-exercise-db v1.1.0 (583f22e) 动作示范图（零二次重编码损失）。

仅使用 Python 3.10+ 标准库。会核验 sources/exercises.json 的 SHA-256 指纹，
按需补齐 app/src/main/assets/exercises/<id>/0.jpg|1.jpg 以及轻量索引 exercise_media_index.json。

常用命令：
  python3 tools/media.py              # 增量检查：已齐全则跳过，缺失时自动拉取补齐
  python3 tools/media.py --check      # 仅校验索引与本地图片完整性（不联网、不写入）
  python3 tools/media.py --force      # 清空本地图片并重新拉取全量原图
  python3 tools/media.py --soft-fail  # 构建期调用：网络失败时仅打印警告并正常退出
"""
from pathlib import Path
import argparse
import hashlib
import json
import shutil
import sys
import tarfile
import tempfile
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
DATA = ROOT / "sources"
RAW_JSON = DATA / "exercises.json"
PIN_SHA = DATA / "sha256.txt"
ASSETS = ROOT / "app/src/main/assets"
OUT_DIR = ASSETS / "exercises"
INDEX_OUT = ASSETS / "exercise_media_index.json"

REV = "583f22e"
TAR_URL = f"https://codeload.github.com/yuhonas/free-exercise-db/tar.gz/{REV}"

# 仅映射经核验完全一致的基础动作 ID；ex8（哑铃罗马尼亚硬拉）上游无严格对应项，保持留空。
LEGACY_ALIASES = {
    "ex0": "fed:Pullups",
    "ex1": "fed:Pushups",
    "ex2": "fed:Goblet_Squat",
    "ex3": "fed:Plank",
    "ex4": "fed:Burpees",
    "ex5": "fed:One-Arm_Dumbbell_Row",
    "ex6": "fed:Barbell_Bench_Press_-_Medium_Grip",
    "ex7": "fed:Barbell_Squat",
    "ex9": "fed:Standing_Military_Press",
    "ex11": "fed:Wide-Grip_Lat_Pulldown",
    "ex15": "fed:Bodyweight_Squat",
    "ex17": "fed:Dead_Bug",
    "ex23": "fed:Superman",
}


def verify_source() -> list[dict]:
    raw = RAW_JSON.read_bytes()
    actual = hashlib.sha256(raw).hexdigest()
    expected = PIN_SHA.read_text(encoding="utf-8").strip()
    if actual != expected:
        raise ValueError(f"exercises.json 校验失败: {actual} != {expected}")
    data = json.loads(raw)
    if not isinstance(data, list) or not data:
        raise ValueError("exercises.json 内容无效")
    return data


def collect_expected(data: list[dict]) -> tuple[set[str], dict[str, list[str]], int]:
    wanted: set[str] = set()
    fed_index: dict[str, list[str]] = {}
    for m in data:
        eid = m["id"]
        imgs = [
            rel
            for rel in (m.get("images") or [])
            if isinstance(rel, str)
            and rel.endswith((".jpg", ".jpeg", ".png"))
            and ".." not in Path(rel).parts
        ]
        if imgs:
            fed_index[f"fed:{eid}"] = [f"exercises/{rel}" for rel in imgs]
            wanted.update(imgs)

    index: dict[str, list[str]] = dict(sorted(fed_index.items()))
    mapped_legacy = 0
    for legacy_id, fed_id in sorted(LEGACY_ALIASES.items()):
        if fed_id in fed_index:
            index[legacy_id] = fed_index[fed_id]
            mapped_legacy += 1
    return wanted, index, mapped_legacy


def find_missing(wanted: set[str]) -> list[str]:
    missing: list[str] = []
    for rel in sorted(wanted):
        p = OUT_DIR / rel
        if not p.is_file() or p.stat().st_size <= 0:
            missing.append(rel)
    return missing


def write_index_if_changed(index: dict[str, list[str]]) -> bool:
    serialized = json.dumps(index, ensure_ascii=False, separators=(",", ":"))
    if INDEX_OUT.is_file():
        try:
            if INDEX_OUT.read_text(encoding="utf-8") == serialized:
                return False
        except OSError:
            pass
    INDEX_OUT.parent.mkdir(parents=True, exist_ok=True)
    tmp = INDEX_OUT.with_suffix(".tmp")
    tmp.write_text(serialized, encoding="utf-8")
    tmp.replace(INDEX_OUT)
    return True


def is_index_current(index: dict[str, list[str]]) -> bool:
    if not INDEX_OUT.is_file():
        return False
    expected = json.dumps(index, ensure_ascii=False, separators=(",", ":"))
    try:
        return INDEX_OUT.read_text(encoding="utf-8") == expected
    except OSError:
        return False


def copy_from_dir(raw_dir: Path, targets: set[str]) -> tuple[int, int]:
    copied = 0
    total_bytes = 0
    for rel in sorted(targets):
        src = raw_dir / rel
        if not src.is_file():
            raise FileNotFoundError(f"缺少原始图片: {src}")
        dst = OUT_DIR / rel
        dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(src, dst)
        copied += 1
        total_bytes += dst.stat().st_size
    return copied, total_bytes


def extract_from_tar(tgz: Path, targets: set[str]) -> tuple[int, int]:
    copied = 0
    total_bytes = 0
    with tarfile.open(tgz, "r:gz") as tf:
        for member in tf.getmembers():
            if not member.isfile():
                continue
            parts = member.name.split("/", 2)
            if len(parts) == 3 and parts[1] == "exercises" and parts[2] in targets:
                rel = parts[2]
                if ".." in Path(rel).parts:
                    continue
                dst = OUT_DIR / rel
                dst.parent.mkdir(parents=True, exist_ok=True)
                stream = tf.extractfile(member)
                if stream is None:
                    raise ValueError(f"无法读取归档条目: {member.name}")
                content = stream.read()
                dst.write_bytes(content)
                copied += 1
                total_bytes += len(content)
    return copied, total_bytes


def download_archive(dest: Path, timeout: int) -> None:
    req = urllib.request.Request(TAR_URL, headers={"User-Agent": "lianji-media-fetch/1.0"})
    with urllib.request.urlopen(req, timeout=timeout) as resp, dest.open("wb") as out:
        shutil.copyfileobj(resp, out)


def run(args: argparse.Namespace) -> int:
    data = verify_source()
    wanted, index, mapped_legacy = collect_expected(data)
    missing = find_missing(wanted)
    index_ok = is_index_current(index)

    if args.check:
        present = len(wanted) - len(missing)
        total_mb = (
            sum((OUT_DIR / rel).stat().st_size for rel in wanted if (OUT_DIR / rel).is_file())
            / 1024
            / 1024
            if OUT_DIR.exists()
            else 0.0
        )
        print(
            f"动作图校验：索引 {'最新' if index_ok else '需更新'}，"
            f"本地图片 {present}/{len(wanted)} 张（{total_mb:.2f} MB），"
            f"缺失 {len(missing)} 张。"
        )
        return 0 if (index_ok and not missing) else 1

    if not args.force and not missing:
        updated = write_index_if_changed(index)
        suffix = "，并已同步索引文件" if updated else ""
        print(f"动作示范图已齐全（{len(wanted)}/{len(wanted)} 张），跳过拉取{suffix}。")
        return 0

    if args.force:
        targets = set(wanted)
    else:
        targets = set(missing)

    print(f"检测到缺失 {len(targets)}/{len(wanted)} 张动作示范图，开始按需拉取…")

    if args.source:
        src_path = Path(args.source).expanduser().resolve()
        if not src_path.exists():
            raise FileNotFoundError(f"指定的本地源不存在: {src_path}")
        if args.force and OUT_DIR.exists():
            shutil.rmtree(OUT_DIR)
        OUT_DIR.mkdir(parents=True, exist_ok=True)
        if src_path.is_dir():
            copied, total_bytes = copy_from_dir(src_path, targets)
        else:
            copied, total_bytes = extract_from_tar(src_path, targets)
    else:
        with tempfile.TemporaryDirectory(prefix="lianji_media_") as tmp_dir:
            tgz = Path(tmp_dir) / f"fed_{REV}.tar.gz"
            print(f"正在下载 {TAR_URL} …")
            download_archive(tgz, timeout=args.timeout)
            if args.force and OUT_DIR.exists():
                shutil.rmtree(OUT_DIR)
            OUT_DIR.mkdir(parents=True, exist_ok=True)
            copied, total_bytes = extract_from_tar(tgz, targets)

    if copied != len(targets):
        raise ValueError(f"图片数量不一致: 写入 {copied} != 预期 {len(targets)}")

    write_index_if_changed(index)
    remaining = find_missing(wanted)
    if remaining:
        raise ValueError(f"拉取完成后仍有 {len(remaining)} 张缺失")

    print(
        f"已补齐 {copied} 张原始 JPG（{total_bytes / 1024 / 1024:.2f} MB），"
        f"有图动作 {len(index) - mapped_legacy} 项 + 基础动作映射 {mapped_legacy} 项，"
        f"索引文件 {INDEX_OUT.stat().st_size / 1024:.1f} KB。"
    )
    return 0


def main() -> None:
    parser = argparse.ArgumentParser(description="按需拉取并校验练迹动作示范图（离线 JPG）")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--check", action="store_true", help="仅校验索引与本地图片完整性，不下载不修改")
    mode.add_argument("--force", action="store_true", help="清空现有图片目录并重新拉取全量图片")
    parser.add_argument("--source", help="从本地已解压图片目录或 tar.gz 归档读取")
    parser.add_argument("--timeout", type=int, default=45, help="下载超时秒数（默认 45）")
    parser.add_argument("--soft-fail", action="store_true", help="拉取失败时仅打印警告并退出 0（供构建期使用）")
    args = parser.parse_args()

    try:
        sys.exit(run(args))
    except Exception as exc:
        if args.soft_fail:
            print(f"[警告] 动作示范图按需拉取失败，已跳过（运行时将显示“暂无示范图”占位）: {exc}", file=sys.stderr)
            sys.exit(0)
        print(f"[错误] {exc}", file=sys.stderr)
        sys.exit(1)


if __name__ == "__main__":
    main()

# Kaggle kernel (بيتبعت من تطبيق ظل): يدرّب النموذج ← يحوّله لـ .litertlm ← يرفعه على Hugging Face
import os, sys, glob, subprocess, traceback, json, time

HF_TOKEN = "__HF_TOKEN__"
USER = "__HF_USER__"
RUN = "__RUN_ID__"
BASE = "__BASE__"
W = "/kaggle/working"
MODEL_REPO = f"{USER}/zill-model"
os.environ["HF_TOKEN"] = HF_TOKEN
os.environ["BASE"] = BASE
os.environ["DATA_REPO"] = f"{USER}/zill-train"


def sh(cmd):
    print(">>", cmd, flush=True)
    r = subprocess.run(cmd, shell=True, capture_output=True, text=True)
    print(r.stdout[-2500:])
    print(r.stderr[-2500:])
    if r.returncode != 0:
        raise RuntimeError("%s فشل (%s):\n%s" % (cmd.split()[0], r.returncode, (r.stderr or r.stdout)[-1500:]))
    return r.stdout


def up_file(local, name):
    from huggingface_hub import HfApi
    HfApi(token=HF_TOKEN).upload_file(path_or_fileobj=local, path_in_repo=name, repo_id=MODEL_REPO, repo_type="model")


def up_text(txt, name):
    p = W + "/_t.txt"
    open(p, "w", encoding="utf-8").write(txt)
    up_file(p, name)


TRAIN = r'''
import os, json, torch
from datasets import load_dataset
from huggingface_hub import hf_hub_download
from peft import LoraConfig, get_peft_model
from transformers import (AutoModelForCausalLM, AutoTokenizer, Trainer, TrainingArguments, DataCollatorForSeq2Seq)

BASE = os.environ["BASE"]
path = hf_hub_download(os.environ["DATA_REPO"], "train.jsonl", repo_type="dataset", token=os.environ["HF_TOKEN"])
tok = AutoTokenizer.from_pretrained(BASE)
big = ("1.5B" in BASE) or ("3B" in BASE)
model = AutoModelForCausalLM.from_pretrained(BASE).float()      # float32 + fp16 autocast (T4 مفيهوش bf16)
if big:                                                         # النموذج الكبير: نوفّر ذاكرة الـ GPU
    model.config.use_cache = False
    model.gradient_checkpointing_enable()
    model.enable_input_require_grads()
model = get_peft_model(model, LoraConfig(r=(32 if big else 16), lora_alpha=(64 if big else 32), lora_dropout=0.05, target_modules="all-linear", task_type="CAUSAL_LM"))

def enc(ex):
    m = ex["messages"]
    full = tok.apply_chat_template(m, tokenize=False)
    prompt = tok.apply_chat_template(m[:-1], tokenize=False, add_generation_prompt=True)
    ids = tok(full, truncation=True, max_length=512)["input_ids"]
    n = min(len(tok(prompt)["input_ids"]), len(ids))
    return {"input_ids": ids, "attention_mask": [1] * len(ids), "labels": [-100] * n + ids[n:]}   # بنتعلّم الرد بس

ds = load_dataset("json", data_files=path, split="train").shuffle(seed=1)
sp = ds.train_test_split(test_size=0.05, seed=1)
tr = sp["train"].map(enc, remove_columns=sp["train"].column_names)
ev = sp["test"].map(enc, remove_columns=sp["test"].column_names)

args = TrainingArguments(output_dir="/kaggle/working/lora", num_train_epochs=(3 if len(tr) < 6000 else 2),
                         per_device_train_batch_size=(2 if big else 8),
                         gradient_accumulation_steps=(8 if big else 2), learning_rate=(1e-4 if big else 2e-4), lr_scheduler_type="cosine",
                         warmup_ratio=0.03, logging_steps=20, save_strategy="no", fp16=True, report_to=[])
t = Trainer(model=model, args=args, train_dataset=tr, eval_dataset=ev,
            data_collator=DataCollatorForSeq2Seq(tok, padding=True, label_pad_token_id=-100))
t.train()
res = t.evaluate()
print("EVAL", res)
json.dump({"eval_loss": res.get("eval_loss"), "train_examples": len(tr)}, open("/kaggle/working/metrics.json", "w"))
m = t.model.merge_and_unload()
m.save_pretrained("/kaggle/working/zill-merged", safe_serialization=True)
tok.save_pretrained("/kaggle/working/zill-merged")
'''

try:
    sh("pip -q install -U peft datasets accelerate huggingface_hub")
    open(W + "/train.py", "w").write(TRAIN)
    sh("python " + W + "/train.py")
    # التحويل في بيئة منفصلة عشان ما يبوّظش مكتبات التدريب
    sh("python -m venv " + W + "/v")
    sh(W + "/v/bin/pip -q install litert-torch")
    sh(W + "/v/bin/litert-torch export_hf --model=" + W + "/zill-merged --output_dir=" + W +
       "/out --quantization_recipe=dynamic_wi8_afp32 --bundle_litert_lm=true")
    files = glob.glob(W + "/out/**/*.litertlm", recursive=True)
    if not files:
        raise RuntimeError("التحويل خلص من غير ملف .litertlm. الملفات: " + str(glob.glob(W + "/out/**/*", recursive=True))[:500])
    up_file(files[0], "zill_%s.litertlm" % RUN)
    m = json.load(open(W + "/metrics.json"))
    up_text(json.dumps(m), "done_%s.json" % RUN)
    print("DONE")
except Exception:
    tb = traceback.format_exc()
    print(tb)
    try:
        up_text(tb[-3500:], "error_%s.txt" % RUN)
    except Exception as e:
        print("مقدرتش أرفع الخطأ:", e)
    raise

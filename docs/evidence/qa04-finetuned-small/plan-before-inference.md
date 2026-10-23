# QA-04C4: compact Egyptian Arabic/English fine-tune

Prepared23 October2026 at f7167ff8f02586e04e882294b2cb8489b45e415c. Test one checkpoint before changing the default: `IbrahimAmin/code-switched-egyptian-arabic-whisper-small`, revision `9e5bb219bc873b87e03fa156a17000a42a0ea3f9`. The publisher declares Apache2.0 and training for Egyptian Arabic/English code switching; its monolingual warning makes the English control mandatory. Publisher benchmarks are not SaldoVault measurements. The listed training data include FLEURS Arabic train and another code-switch corpus; exact exclusion of these public diagnostic clips is unknown.

Use the existing Whisper converter/runtime and Q2_K quantization. Download weights only to the development host outside Git, validate the966,995,080-byte safetensors file against SHA256 `c73d3f27d829c1ff773f8a23e1d7513f477dbfe8c42fc38276747613cd5f9bd3`, and retain exact conversion/model hashes. No user download, paid service, new speech engine, cloud inference or model-training service. Use GPU where supported; conversion, quantization, Gradle and adb may require CPU. Do not run a heavy build alongside inference.

Before inference, acceptance is fixed:

- Compare the same ten pinned clips and unchanged Unicode normalization from QA-04G1: six mixed Egyptian Arabic/English clips, three read-Arabic controls and one English control. Preserve exact raw references, outputs, audio identities and load/inference timing separately. A passing runner only establishes collection, not accuracy.
- Require mixed edits below the current CPU83/98, Arabic no worse than24/69 and English no worse than0/22. Keep automatic language detection and the existing greedy decoder. Do not tune settings to individual references or select the best output after seeing references.
- Require total ten-clip inference no slower than the fresh current CPU71,382.017ms ceiling. Compare CPU and actual GPU execution separately; graphics/CUDA capability is not proof of Android inference. If the fast candidate fails any language gate, reject it rather than relaxing the criteria. Repeat any qualifying candidate before adoption.
- A qualifying consumer APK must actually bundle the model, remain below150,000,000bytes and transcribe offline without external recognition weights. No adoption based only on a size estimate, host screening, publisher score or a staged instrumentation file. Review license/attribution, native safety and decoder completion limits before distribution.
- Public diagnostic gains alone do not close held-out financial-field accuracy, natural long bilingual recordings, live partial latency, low-end/ARM correctness or production gates. Draft confirmation remains mandatory. A delivered update needs version17+ and the existing owner signer; preserve development16 and its tag.

Source: [publisher model card](https://huggingface.co/IbrahimAmin/code-switched-egyptian-arabic-whisper-small/tree/9e5bb219bc873b87e03fa156a17000a42a0ea3f9).

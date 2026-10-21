#!/usr/bin/env python3
"""Produce explicit static weights; Android must not silently render Manrope's default 200."""
from pathlib import Path
from fontTools.ttLib import TTFont
from fontTools.varLib.instancer import instantiateVariableFont
root=Path(__file__).resolve().parents[1]
for source,prefix in [('manrope-variable.ttf','manrope'),('noto-arabic-variable.ttf','noto_arabic')]:
    for weight in (400,500,600,700):
        font=TTFont(root/'third_party/fonts'/source)
        axes={'wght':weight}
        if any(axis.axisTag=='wdth' for axis in font['fvar'].axes):axes['wdth']=100
        static=instantiateVariableFont(font,axes,inplace=True)
        assert 'fvar' not in static and static['OS/2'].usWeightClass==weight
        static.save(root/'app/src/main/res/font'/f'{prefix}_{weight}.ttf')

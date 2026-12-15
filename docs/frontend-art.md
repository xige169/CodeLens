# CodeLens 插画资源

场景与物件由内置 GPT Image 生成，转为 WebP 后放在 [frontend/public/scenes](../frontend/public/scenes/)。页面无需连接图像服务。改动构图时要核对登录表单、机器人天线位置、横幅标题在窄屏下的裁切，以及两种主题的文字对比度。

| 文件 | 用途 | 生成时的参考图 |
| --- | --- | --- |
| [valley.webp](../frontend/public/scenes/valley.webp) | 登录和注册日景 | 无 |
| [valley-night.webp](../frontend/public/scenes/valley-night.webp) | 登录和注册夜景、评测进度、综合分 | valley |
| [ridge.webp](../frontend/public/scenes/ridge.webp) | 学生题库与教师题目管理的日景 | valley |
| [ridge-night.webp](../frontend/public/scenes/ridge-night.webp) | 题库与题目管理的夜景、模型配置状态 | ridge、valley-night |
| [kit.webp](../frontend/public/scenes/kit.webp) | 提交记录、评测历史、评分标准、模型接入的透明图标集 | valley |

[品牌标志](../frontend/public/logo.svg)与[题目图标](../frontend/src/components/TopicIcon.vue)为独立 SVG。[Breeze](../frontend/src/components/Breeze.vue) 只在场景可见且允许播放时绘制粒子。[评测进度](../frontend/src/components/EvaluationProgress.vue)的星点按服务端状态更新，不根据等待时长推算完成度。

## GPT Image 创作提示词

### valley.webp

Use case: illustration-story. Create an exquisite full bleed 16:9 landscape anime background painting for a coding education product. Original hand painted Japanese animation movie background, sunlit fantasy alpine meadow under a luminous mint turquoise blue summer sky. Lush, fresh, serene, adventurous and full of wonder. High artistic finish, delicate atmospheric perspective, gouache brush textures, graphic shapes and beautiful nuanced colors.
Composition crucial: The main focal subject sits at x=28%, y=70% on a grassy rocky outcrop, a charming small but clear chunky ivory enamel retro-futuristic explorer robot, about 23 percent of canvas HEIGHT, in three quarter side view facing RIGHT. Big rounded rectangular head with dark petrol glass face with two glowing cyan pill eyes, round headphones with orange accents, a tiny ball antenna, mechanical articulated short limbs, a bright persimmon orange expedition backpack. It is sitting using an open silver laptop on its lap, looking at laptop. An adorable intelligent companion. Grasses and tiny colorful orange-red poppies, white wildflowers frame foreground especially bottom left. Beyond robot is vast sweeping blue and green mountain valley with a meandering glimmering turquoise river far below and layers of misty peaks, distant elegant white wind turbines on green ridges. Spectacular billowing warm ivory cumulus clouds on horizon, sunlight pouring from upper left, a couple of tiny dark birds. Upper 45% is predominantly luminous light pale aqua sky with ample open clean light sky in upper left and center, a few long wispy streaks. Keep right half low contrast and distant, just sky, clouds and valley, as will be covered by UI. The robot is the only character, left third lower half, very distinct against light distance. Immersive cinematic wide vista, charming tasteful detailed concept art, feels like a beautiful adventure videogame key visual. NO typography, NO text, NO letters or numbers, NO logos, NO UI, NO borders, no humans, no dark vignette, no 3d render.

### valley-night.webp

Use case: lighting-weather. Edit the supplied painting to a magical crisp clear starlit night, matching the exact framing and shapes, wide 16:9. Same robot, pose, laptop, location, valley, flowers. Luminous ultramarine and midnight petrol blue sky with hundreds of delicate stars and a few very subtle shooting stars across top center, the final soft apricot glow at horizon and moonlit billowing clouds tinted blue, a ribbon of glowing aqua river and little warm lights in villages in the distant valley. Robot antenna glows warm amber, gentle warm laptop screen light illuminates the robot, turquoise eyes glowing. Beautiful faint warm fireflies dancing over foreground flowers. Moody but vivid colors, cinematic Japanese anime background art. Upper left sky should stay fairly dark for white type to be added later. No text or typography, no UI. Keep exact subject size, proportions and placement.

### ridge.webp

Use case: illustration-story. The supplied image is a visual style and character reference. Brand new composition, an ULTRA WIDE thin panoramic 3:1 banner illustration for the same series. Hand painted anime gouache cinematic art. We are looking out from another hilltop across the same sunny mountain valley, the SAME little round ivory robot wearing the same orange backpack stands on RIGHT (x=78% y=55%) on a grassy wildflower hill looking to LEFT through small dark binoculars held up to its eyes. Medium small size, whole robot fits comfortably in middle 55% of image height, blue mountains behind it for contrast. On the far right a tall rustic wooden direction sign with two BLANK arrows and orange fabric ribbons waving in the wind, beautiful red orange poppies in grass at bottom right. On middle ridges a row of elegant white wind turbines and little pale houses lining a winding river. Lush grassy green hills and turquoise distance, towering cream summer clouds in luminous pale aqua sky, small birds. IMPORTANT left third all very misty pale sky rising from a sunlit river, spacious airy light for type to be added later. Keep key content in central horizontal strip, sky at top and flowers and grassy hill at bottom will crop off. Exquisite detailed adventure art, wind in the grass. No text, no numbers, no watermark, no UI. Aspect ratio 3:1, extra panoramic.

### ridge-night.webp

Use case: lighting-weather. Edit image 1 (the ultrawide panoramic scene of explorer robot with binoculars on right and wood sign) to starlit NIGHT. Match its exact 3:1 wide aspect and placement. Image 2 is only a night lighting and palette reference. Same distant blue alpine valley lit by a glowing river, village lights, soft last dusk orange horizon glow, bright amber antenna, orange blossoms, fireflies and stars, a few tiny shooting stars above, blue clouds, beautiful anime. Keep left quarter very dark atmospheric midnight blue mist for white text to be added later. NO text or UI. Exact same composition as image 1.

### kit.webp

Use case: illustration-story. Draw FOUR small beautifully crafted game inventory icons on a TRANSPARENT background in a precise evenly spaced 2x2 grid square canvas. Use the supplied painting only as a style and palette reference. Each icon is a unique isolated object one might find inside this little retro robot's orange backpack. Charming handpainted cel shaded gouache anime details with confidently outlined edges. Consistent slight three-quarter view from above. Teal dark outlines, ivory and golden orange enamel and turquoise details. Each icon is chunky, clear and readable at 64px. Each icon centered in its own quadrant, fills 82% of quadrant, generous transparent gap, no overlap, NO scene, no tile backgrounds, no borders around icons, no typography, no letters or numbers.
Top left center (25%,25%): amber orange outdoor field clipboard, couple pages of cream paper on top, teal checkmarks, tiny orange pencil resting diagonally on top.
Top right center (75%,25%): miniature retro teal and ivory portable monitor, small colorful vertical bar chart glowing on its dark screen, orange accent buttons.
Bottom left center (25%,75%): open ivory pages of thick teal leather hiking field guide book with an orange ribbon bookmark and a little botanical illustration on one page.
Bottom right center (75%,75%): small ivory enamel portable radio box with speaker grille, a tiny dark display showing glowing turquoise waveform, orange knobs and tall ball tipped antenna with two little signal marks.
Only FOUR icons of equal size on transparent canvas. No robot, no backdrop.

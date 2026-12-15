# CodeLens 插画资源

场景与物件由内置 GPT Image 生成，转为 WebP 后放在 [frontend/public/scenes](../frontend/public/scenes/)。页面无需连接图像服务。改动构图时要核对登录表单、机器人天线位置、横幅标题在窄屏下的裁切，以及两种主题的文字对比度。

| 文件 | 用途 | 生成时的参考图 |
| --- | --- | --- |
| [valley.webp](../frontend/public/scenes/valley.webp) | 登录和注册日景 | 无 |
| [valley-night.webp](../frontend/public/scenes/valley-night.webp) | 登录和注册夜景、评测进度 | valley |
| [ridge.webp](../frontend/public/scenes/ridge.webp) | 初版题库日景（留作参考） | valley |
| [ridge-night.webp](../frontend/public/scenes/ridge-night.webp) | 模型配置状态 | ridge、valley-night |
| [train.webp](../frontend/public/scenes/train.webp) | 学生题库日景 | valley |
| [train-night.webp](../frontend/public/scenes/train-night.webp) | 学生题库夜景 | train、valley-night |
| [studio.webp](../frontend/public/scenes/studio.webp) | 教师题目管理日景 | valley |
| [studio-night.webp](../frontend/public/scenes/studio-night.webp) | 教师题目管理夜景 | studio |
| [observatory.webp](../frontend/public/scenes/observatory.webp) | 评测报告 | valley-night |
| [kit.webp](../frontend/public/scenes/kit.webp) | 提交记录、评测历史、评分标准、模型接入的透明图标集 | valley |

[品牌标志](../frontend/public/logo.svg)与[等高线底纹](../frontend/public/contours.svg)为独立 SVG。题目不绑定图片。[Breeze](../frontend/src/components/Breeze.vue) 只在场景可见且允许播放时绘制粒子。[评测进度](../frontend/src/components/EvaluationProgress.vue)的星点按服务端状态更新，不根据等待时长推算完成度。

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

### train.webp

Use case: illustration-story. The attached image is a style and character identity reference only. New extra wide 3:1 panoramic Japanese handpainted anime background for the top of a web page. A dynamic cinematic alpine train journey in the same world. On RIGHT a charming small retro-futuristic turquoise and warm ivory mountain train, seen from front left at three-quarter angle heading LEFT toward us across a curving old stone arched viaduct, a narrow orange stripe on its side and warm headlight. In the open cab side window near x=74%,y=48% leans the same adorable ivory enamel robot with round orange headphones, black teal face with glowing mint pill eyes, little ball antenna, leaning out to wave. Clear focal point, keep robot very readable. Flower-covered green alpine slopes, orange poppies, little houses, a distant sparkling blue lake, snowy mountain ranges, birds, graceful fluffy cumulus in a vivid cyan sky. Rich gorgeous art direction, expressive colorful confident gouache and linework, vintage rail travel poster meets animation key visual.
LAYOUT essential: upper 20 percent entire image open clear pale luminous mint blue SKY for website navigation, no objects near top. LEFT 42 percent is bright almost white pale aqua sky and very distant pale clouds with a low misty valley below y=70%, empty and very light for overlaying dark text, no foreground at left. Train, viaduct, robot and all the interesting detail on the RIGHT half, train emerges from right edge, nose pointing toward the middle left, in central vertical 55% of frame. Show a few lush green leaves on extreme right edge for depth. Full bleed ultrawide 3:1. NO letters or numbers, no typography, no logos, no UI or borders.

### train-night.webp

Use case: lighting-weather. Edit image 1 the train painting to a magical STARRY NIGHT. Exact same ultra-wide 3:1 layout and proportions, same objects, but now the train headlights cast a golden beam and the train windows glow warm like lanterns, fireflies, village lights reflect in the lake, a shooting star and countless delicate stars across a clear dark blue sky with deep blue clouds toward the horizon. Keep the left side including bottom left distant and dark navy blue for white text to be added later. Keep cozy luminous train and same robot. Image 2 is night color palette reference ONLY. No text, no letters, no UI. Full bleed.

### studio.webp

Use case: illustration-story. Use reference for character identity and art direction only. Create new panoramic 3:1 page background, anime gouache. An idyllic sky-lit teacher's alpine workshop with a large sunlit wooden desk on the RIGHT next to a wide open window overlooking mint blue alpine mountains and summer clouds. Same small retro-futuristic ivory enamel robot with teal glass visor, round orange headphones, antenna, glowing turquoise eyes in three quarter view at x=73%, y=53%. It is thoughtfully working on a big open cream paper sketchbook with a chunky yellow pencil in hand, wearing small round brass glasses. A warm orange enamel mug, stack of colorful hardcover books, potted greenery, a small vintage brass desk lamp, handwritten notes with diagrams pinned against wooden wall on far right. Green leaves, dancing light and shadows, cozy breezy atmosphere. Robot's head entirely BELOW top 25%, keep upper fifth pale and calm, no foreground on top edge. Left 50 percent of painting is just the OPEN VIEW OUT THE WINDOW of very light pastel pale aqua mint sky, misty light mountains on horizon, airy, open, almost white, ample space for dark text, NO objects on left. Foreground fades to light at left. Rich confident paint, a bit of nostalgia. No readable text, no letters or numbers, no UI, no frames. Full bleed ultra wide 3:1.

### studio-night.webp

Use case: lighting-weather. Change the supplied 3:1 ultrawide desk scene to night, exact same proportions and layout, the same robot with glasses sketching. Glowing warm golden desk lamp switched on, stars and snowy mountain silhouettes through window in moonlight, candlelit little village lights. Left side should be very dark navy blue with a few tiny stars allowing white type overlay later. Beautiful deep blues and amber lights. Top fifth dark. No text, no UI, no borders.

### observatory.webp

Use case: illustration-story. Use supplied image for character and art style reference. NEW cinematic extra wide 3:1 panoramic scene. The tiny ivory robot in its cute orange backpack sits on the curved copper roof of an alpine astronomical observatory, looking through a big vintage brass telescope on a tripod pointed upwards diagonally left, surrounded by glowing fireflies, warm amber light. Robot at x=77%,y=50%, central right, warm orange headphones, ball antenna, mint eyes. A magnificent dark star-filled night sky of navy blue with a crescent moon at x=63% y=26%, a thin shooting star, deep blue clouds with warm horizon and snowy mountain silhouettes at the bottom, distant village lights. A sliver of brass observatory dome on extreme right. LEFT 50 percent of panorama is FULLY DARK NAVY NIGHT SKY with a few sparse tiny stars as negative space for text, no objects. Main action concentrated in the right central part of the image. Vivid enchanting Japanese handpainted animation key visual, full bleed. No text, no UI, no border.
